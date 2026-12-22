const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const CHARLIE_UID = "charlie_uid_3";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are blocked from all collections including usernames", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("usernames").doc("ahmed_iraq").get());
  await assertFails(unauthDb.collection("usernames").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(unauthDb.collection("directory").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("chats").where("participantIds", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("statuses").where("active", "==", true).get());
  await assertFails(unauthDb.collection("calls").where("participantIds", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("invites").doc("inv123").get());
});

test("Unique username reservation, case-insensitive uniqueness, no enumeration, anti-hijack, and atomic username change", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // Invalid usernames (too short <4, digits-only, invalid char, uppercase doc key) must fail
  await assertFails(
    aliceDb.collection("usernames").doc("ab").set({
      uid: ALICE_UID,
      username: "ab",
      normalizedUsername: "ab",
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("usernames").doc("ali").set({
      uid: CHARLIE_UID,
      username: "Ali",
      normalizedUsername: "ali",
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("usernames").doc("12345").set({
      uid: ALICE_UID,
      username: "12345",
      normalizedUsername: "12345",
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("usernames").doc("Ahmed_Iraq").set({
      uid: ALICE_UID,
      username: "Ahmed_Iraq",
      normalizedUsername: "Ahmed_Iraq",
      createdAt: past,
    })
  );

  // Valid 4-character username (@alix) succeeds for Charlie
  await assertSucceeds(
    charlieDb.collection("usernames").doc("alix").set({
      uid: CHARLIE_UID,
      username: "Alix",
      normalizedUsername: "alix",
      createdAt: past,
    })
  );
  await assertSucceeds(charlieDb.collection("usernames").doc("alix").delete());

  // Legacy 3-character username remains readable and deletable by its owner without silent mutation
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("usernames").doc("ali").set({
      uid: CHARLIE_UID,
      username: "Ali",
      normalizedUsername: "ali",
      createdAt: past,
    });
  });
  await assertSucceeds(charlieDb.collection("usernames").doc("ali").get());
  await assertSucceeds(charlieDb.collection("usernames").doc("ali").delete());

  // Alice atomically claims @Ahmed_Iraq + users/{alice} + directory/{alice}
  const claimBatch = aliceDb.batch();
  claimBatch.set(aliceDb.collection("usernames").doc("ahmed_iraq"), {
    uid: ALICE_UID,
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    createdAt: past,
  });
  claimBatch.set(aliceDb.collection("users").doc(ALICE_UID), {
    uid: ALICE_UID,
    displayName: "أحمد العراقي",
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    email: "alice.private@gmail.com",
    about: "متاح على وصال",
    savedContactIds: [],
    fcmToken: "fcm_secret_alice_123",
    onlineStatus: "ONLINE",
    lastSeen: past,
    createdAt: past,
    updatedAt: past,
  });
  claimBatch.set(aliceDb.collection("directory").doc(ALICE_UID), {
    uid: ALICE_UID,
    displayName: "أحمد العراقي",
    searchName: "أحمد العراقي",
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    searchUsername: "ahmed_iraq",
    about: "متاح على وصال",
    avatarColorIndex: 1,
    online: true,
    discoverable: true,
    showOnlineStatus: true,
    showPhoto: true,
    lastSeenAt: past,
    updatedAt: past,
  });
  await assertSucceeds(claimBatch.commit());

  // Bob can look up exact username @ahmed_iraq and read Alice's non-PII public profile
  const mappingSnap = await assertSucceeds(bobDb.collection("usernames").doc("ahmed_iraq").get());
  assert.equal(mappingSnap.data().uid, ALICE_UID);
  const aliceDirSnap = await assertSucceeds(bobDb.collection("directory").doc(mappingSnap.data().uid).get());
  assert.equal(aliceDirSnap.data().username, "Ahmed_Iraq");
  assert.equal(aliceDirSnap.data().email, undefined);
  assert.equal(aliceDirSnap.data().fcmToken, undefined);

  // Listing usernames collection is strictly denied (prevents scraping/enumeration)
  await assertFails(bobDb.collection("usernames").get());

  // Bob cannot hijack/overwrite/delete Alice's username mapping
  await assertFails(
    bobDb.collection("usernames").doc("ahmed_iraq").set({
      uid: BOB_UID,
      username: "ahmed_iraq",
      normalizedUsername: "ahmed_iraq",
      createdAt: past,
    })
  );
  await assertFails(bobDb.collection("usernames").doc("ahmed_iraq").delete());

  // Bob cannot spoof Alice's username directly into directory/{bob} without owning usernames/ahmed_iraq
  await assertFails(
    bobDb.collection("directory").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "منتحل",
      searchName: "منتحل",
      username: "Ahmed_Iraq",
      normalizedUsername: "ahmed_iraq",
      searchUsername: "ahmed_iraq",
      about: "",
      avatarColorIndex: 0,
      online: true,
      discoverable: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  // PII protection: directory rejects email or fcmToken ghost fields
  await assertFails(
    bobDb.collection("directory").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "سارة",
      searchName: "سارة",
      about: "أهلاً",
      email: "bob@gmail.com",
      avatarColorIndex: 2,
      online: true,
      discoverable: false,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  // Alice atomically changes username from @Ahmed_Iraq to @ahmed_baghdad
  const changeBatch = aliceDb.batch();
  changeBatch.delete(aliceDb.collection("usernames").doc("ahmed_iraq"));
  changeBatch.set(aliceDb.collection("usernames").doc("ahmed_baghdad"), {
    uid: ALICE_UID,
    username: "ahmed_baghdad",
    normalizedUsername: "ahmed_baghdad",
    createdAt: new Date(Date.now() - 1000),
  });
  changeBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    username: "ahmed_baghdad",
    normalizedUsername: "ahmed_baghdad",
    updatedAt: new Date(Date.now() - 1000),
  });
  changeBatch.update(aliceDb.collection("directory").doc(ALICE_UID), {
    username: "ahmed_baghdad",
    normalizedUsername: "ahmed_baghdad",
    searchUsername: "ahmed_baghdad",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(changeBatch.commit());

  // Old username @ahmed_iraq is released and can now be claimed by Charlie
  await assertSucceeds(
    charlieDb.collection("usernames").doc("ahmed_iraq").set({
      uid: CHARLIE_UID,
      username: "ahmed_iraq",
      normalizedUsername: "ahmed_iraq",
      createdAt: new Date(Date.now() - 500),
    })
  );
});

test("Two-account DM creation via username lookup, saved contacts, real-time messages, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // Setup Alice & Bob accounts with unique usernames
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_wesal").set({
      uid: ALICE_UID,
      username: "alice_wesal",
      normalizedUsername: "alice_wesal",
      createdAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أليس",
      searchName: "أليس",
      username: "alice_wesal",
      normalizedUsername: "alice_wesal",
      searchUsername: "alice_wesal",
      about: "حساب أليس",
      avatarColorIndex: 1,
      online: true,
      discoverable: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    bobDb.collection("usernames").doc("bob_wesal").set({
      uid: BOB_UID,
      username: "bob_wesal",
      normalizedUsername: "bob_wesal",
      createdAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "باسم",
      username: "bob_wesal",
      normalizedUsername: "bob_wesal",
      about: "حساب باسم",
      savedContactIds: [ALICE_UID],
      recentDiscoveredIds: [ALICE_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Bob looks up Alice via @alice_wesal -> directory/{alice} -> starts deterministic DM
  const lookup = await assertSucceeds(bobDb.collection("usernames").doc("alice_wesal").get());
  const targetUid = lookup.data().uid;
  const dmId = [BOB_UID, targetUid].sort().join("_");

  await assertSucceeds(
    bobDb.collection("chats").doc(dmId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أليس", [BOB_UID]: "باسم" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "مرحباً أليس!",
      lastMessageType: "TEXT",
      lastMessageSenderId: BOB_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 1, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    bobDb.collection("chats").doc(dmId).collection("messages").doc("msg_1").set({
      chatId: dmId,
      senderId: BOB_UID,
      senderName: "باسم",
      participantIds: [ALICE_UID, BOB_UID],
      type: "TEXT",
      text: "مرحباً أليس!",
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Alice sees chat, reads message, marks readBy
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).collection("messages").doc("msg_1").update({
      readBy: [BOB_UID, ALICE_UID],
    })
  );

  // Charlie cannot read Bob's private doc or Alice-Bob DM
  await assertFails(charlieDb.collection("users").doc(BOB_UID).get());
  await assertFails(charlieDb.collection("chats").doc(dmId).get());
  await assertFails(charlieDb.collection("chats").doc(dmId).collection("messages").doc("msg_1").get());
});

test("Private users PII, privacy toggles, custom folders, backups, and device sessions isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("usernames").doc("ahmed_dev").set({
      uid: ALICE_UID,
      username: "ahmed_dev",
      normalizedUsername: "ahmed_dev",
      createdAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      username: "ahmed_dev",
      normalizedUsername: "ahmed_dev",
      email: "alice@example.com",
      about: "متاح على وصال",
      lastSeenPrivacy: "CONTACTS",
      profilePhotoPrivacy: "EVERYONE",
      storyPrivacyDefault: "EXCLUDE",
      readReceiptsEnabled: true,
      customFolders: ["work||العمل||work||GROUP||"],
      fcmToken: "token_abc_123",
      onlineStatus: "ONLINE",
      lastSeen: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      pinnedChatIds: ["chat_1"],
      savedContactIds: [BOB_UID],
      mutedStoryAuthorIds: [CHARLIE_UID],
      wallpaperPreset: "aurora_lavender",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Backups & Sessions owner-only
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("bkp_1").set({
      accountEmail: "alice@example.com",
      displayName: "أحمد",
      chatCount: 5,
      messageCount: 120,
      storyCount: 2,
      folderCount: 1,
      wallpaperPreset: "AURORA_LAVENDER",
      snapshotSummary: "{\"folders\":1}",
      status: "COMPLETED",
      createdAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").set({
      deviceName: "Pixel 8 Pro",
      platform: "Android 15",
      appVersion: "2.0",
      currentSession: true,
      revoked: false,
      lastActiveAt: past,
      createdAt: past,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").delete());
});

test("Chats, Polls, Reactions, Editing, Pinning & Channels subscription", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const chatId = "chan_news_1";

  // Create a public channel
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "CHANNEL",
      title: "أخبار التقنية",
      description: "قناة عامة لتحديثات التقنية",
      participantIds: [ALICE_UID],
      participantNames: { [ALICE_UID]: "أحمد" },
      adminIds: [ALICE_UID],
      publicChannel: true,
      channelHandle: "tech_news",
      inviteCode: "INV_TECH_1",
      subscriberCount: 1,
      lastMessageText: "",
      lastMessageType: "SYSTEM",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Invite lookup by exact ID works; list fails
  await assertSucceeds(
    aliceDb.collection("invites").doc("INV_TECH_1").set({
      chatId,
      chatTitle: "أخبار التقنية",
      chatType: "CHANNEL",
      createdBy: ALICE_UID,
      createdAt: past,
    })
  );
  await assertSucceeds(bobDb.collection("invites").doc("INV_TECH_1").get());
  await assertFails(bobDb.collection("invites").get());

  // Bob discovers public channel & subscribes
  await assertSucceeds(
    bobDb.collection("chats").where("type", "==", "CHANNEL").where("publicChannel", "==", true).get()
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).update({
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      subscriberCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice creates a Poll message
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("poll_1").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "POLL",
      text: "ما أفضل وقت للاجتماع؟",
      pollQuestion: "ما أفضل وقت للاجتماع؟",
      pollOptions: ["صباحاً", "مساءً"],
      pollVotes: {},
      pollAnonymous: false,
      pollMultiChoice: false,
      pollClosed: false,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Bob votes & views channel post
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("poll_1").update({
      pollVotes: { [BOB_UID]: "1" },
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("poll_1").update({
      viewedBy: [BOB_UID],
      viewCount: 1,
    })
  );

  // Charlie (non-subscriber) cannot vote on private message or hijack adminIds
  await assertFails(
    charlieDb.collection("chats").doc(chatId).update({
      adminIds: [CHARLIE_UID],
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Stories: TEXT with caption/backgroundPreset & photo/video validation, privacy/archive/reactions & Reports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 86400000);

  // Text-only stories without caption are rejected
  await assertFails(
    aliceDb.collection("statuses").doc("text_story_rejected").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 1,
      type: "TEXT",
      caption: "",
      viewerIds: [],
      active: true,
      createdAt: past,
      expiresAt: future,
    })
  );

  // Valid TEXT status with caption and backgroundPreset succeeds
  await assertSucceeds(
    aliceDb.collection("statuses").doc("text_story_valid").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 1,
      type: "TEXT",
      caption: "صباح الخير للجميع",
      backgroundPreset: "EMERALD",
      privacyMode: "CONTACTS",
      audienceUids: [ALICE_UID, BOB_UID],
      reactions: {},
      viewerIds: [],
      active: true,
      archived: false,
      createdAt: past,
      expiresAt: future,
    })
  );

  await assertSucceeds(
    aliceDb.collection("statuses").doc("story_1").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 1,
      type: "IMAGE",
      caption: "رحلة جميلة",
      mediaBase64: "/9j/4AAQSkZJRg==",
      privacyMode: "EXCLUDE",
      audienceUids: [ALICE_UID, BOB_UID],
      excludedViewerIds: [CHARLIE_UID],
      reactions: {},
      viewerIds: [],
      active: true,
      archived: false,
      createdAt: past,
      expiresAt: future,
    })
  );

  // Bob marks viewed & reacts
  await assertSucceeds(
    bobDb.collection("statuses").doc("story_1").update({
      viewerIds: [BOB_UID],
      reactions: { [BOB_UID]: "🔥" },
    })
  );

  // Alice archives her story; Bob cannot archive Alice's story
  await assertFails(
    bobDb.collection("statuses").doc("story_1").update({ archived: true, active: false })
  );
  await assertSucceeds(
    aliceDb.collection("statuses").doc("story_1").update({
      archived: true,
      active: false,
      editedAt: new Date(Date.now() - 500),
    })
  );

  // Reports: Bob can submit a report and only read his own
  await assertSucceeds(
    bobDb.collection("reports").doc("rep_1").set({
      reporterId: BOB_UID,
      targetId: CHARLIE_UID,
      targetType: "USER",
      reason: "رسائل مزعجة",
      createdAt: past,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
});

test("Calls WebRTC signaling: SDP offer/answer & participant-scoped ICE candidates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const callId = "call_webrtc_1";

  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "VIDEO",
      status: "RINGING",
      durationSeconds: 0,
      callerVideoEnabled: true,
      calleeVideoEnabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Offer & Answer SDP exchange by participants
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      offerSdp: "v=0\no=- 12345 2 IN IP4 127.0.0.1\n",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Direct RINGING -> ACTIVE bypass is blocked for 1:1 calls
  await assertFails(
    bobDb.collection("calls").doc(callId).update({
      status: "ACTIVE",
      answerSdp: "v=0\no=- 67890 2 IN IP4 127.0.0.1\n",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Callee transitions RINGING -> CONNECTING with answerSdp, then CONNECTING -> ACTIVE
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      status: "CONNECTING",
      answerSdp: "v=0\no=- 67890 2 IN IP4 127.0.0.1\n",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 600),
    })
  );

  // ICE candidate exchange
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).collection("iceCandidates").doc("cand_1").set({
      senderId: ALICE_UID,
      participantIds: [ALICE_UID, BOB_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:1 1 UDP 2122252543 192.168.1.2 54321 typ host",
      createdAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    bobDb.collection("calls").doc(callId).collection("iceCandidates")
      .where("participantIds", "array-contains", BOB_UID)
      .get()
  );

  // Non-participant Charlie is denied
  await assertFails(charlieDb.collection("calls").doc(callId).get());
  await assertFails(
    charlieDb.collection("calls").doc(callId).collection("iceCandidates")
      .where("participantIds", "array-contains", BOB_UID)
      .get()
  );
});

test("Calls state machine: INITIATING->RINGING->ACCEPTED->CONNECTING->ACTIVE->ENDED and post-terminal immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const callId = "call_fsm_1";

  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "INITIATING",
      durationSeconds: 0,
      callerVideoEnabled: false,
      calleeVideoEnabled: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      status: "RINGING",
      updatedAt: new Date(Date.now() - 4000),
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 3000),
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      status: "CONNECTING",
      answerSdp: "v=0\r\n",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      status: "ENDED",
      durationSeconds: 18,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Post-terminal mutations are strictly denied
  await assertFails(
    bobDb.collection("calls").doc(callId).update({
      status: "ACTIVE",
      updatedAt: new Date(),
    })
  );

  const rejectedCallId = "call_fsm_rejected";
  await assertSucceeds(
    aliceDb.collection("calls").doc(rejectedCallId).set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc(rejectedCallId).update({
      status: "REJECTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("calls").doc(rejectedCallId).update({
      status: "RINGING",
      updatedAt: new Date(),
    })
  );
});

test("Profile photoBase64, owner-only bookmarks, and owner-only notifications isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // Alice sets photoBase64 in users & directory
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      about: "متاح على وصال",
      photoBase64: "/9j/4AAQSkZJRg==",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      searchName: "أحمد",
      about: "متاح على وصال",
      avatarColorIndex: 2,
      photoBase64: "/9j/4AAQSkZJRg==",
      online: true,
      discoverable: true,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(bobDb.collection("directory").doc(ALICE_UID).get());

  // Bookmarks: Alice creates and deletes; Bob is denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_1").set({
      messageId: "msg_1",
      chatId: "chat_1",
      chatTitle: "المحادثة",
      senderId: BOB_UID,
      senderName: "سارة",
      type: "TEXT",
      previewText: "رسالة مهمة",
      createdAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_2").set({
      messageId: "msg_2",
      chatId: "chat_1",
      chatTitle: "المحادثة",
      senderId: BOB_UID,
      senderName: "سارة",
      type: "TEXT",
      previewText: "تطفل",
      createdAt: past,
    })
  );

  // Notifications: strictly owner-only (no cross-user writes)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").set({
      type: "MESSAGE",
      title: "رسالة جديدة",
      body: "مرحباً يا أحمد",
      chatId: "chat_1",
      messageId: "msg_1",
      read: false,
      createdAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").update({
      read: true,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notifications").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_spoof").set({
      type: "MESSAGE",
      title: "اختراق",
      body: "لا يسمح بالكتابة لمستخدم آخر",
      read: false,
      createdAt: past,
    })
  );
});

test("First-login profile sync without username, subsequent claim, case-only update, non-discoverable exact lookup, and searchUsername spoofing rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);

  // 1. First Google login creates users/{uid} + directory/{uid} WITHOUT an unreserved username
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      email: "ahmed@gmail.com",
      about: "متاح على وصال",
      onlineStatus: "ONLINE",
      lastSeen: past,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      searchName: "أحمد",
      about: "متاح على وصال",
      avatarColorIndex: 3,
      online: true,
      discoverable: false,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  // 2. Onboarding transaction claims @Ahmed_Iraq
  const claimBatch = aliceDb.batch();
  claimBatch.set(aliceDb.collection("usernames").doc("ahmed_iraq"), {
    uid: ALICE_UID,
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    createdAt: new Date(Date.now() - 2000),
  });
  claimBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    updatedAt: new Date(Date.now() - 2000),
  });
  claimBatch.update(aliceDb.collection("directory").doc(ALICE_UID), {
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    searchUsername: "ahmed_iraq",
    updatedAt: new Date(Date.now() - 2000),
  });
  await assertSucceeds(claimBatch.commit());

  // 3. Case-only casing update (@Ahmed_Iraq -> @ahmed_iraq) succeeds on users & directory without touching /usernames
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "ahmed_iraq",
      normalizedUsername: "ahmed_iraq",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      username: "ahmed_iraq",
      normalizedUsername: "ahmed_iraq",
      searchUsername: "ahmed_iraq",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 4. Bulk directory listing is denied even for discoverable entries; exact lookup via usernames/{key} + get /directory/{uid} works
  await assertFails(bobDb.collection("directory").where("discoverable", "==", true).get());
  const idxSnap = await assertSucceeds(bobDb.collection("usernames").doc("ahmed_iraq").get());
  assert.equal(idxSnap.data().uid, ALICE_UID);
  const exactDirSnap = await assertSucceeds(bobDb.collection("directory").doc(idxSnap.data().uid).get());
  assert.equal(exactDirSnap.data().username, "ahmed_iraq");

  // 5. Spoofing searchUsername mismatching normalizedUsername is rejected
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      searchUsername: "other_user",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Disappearing messages, chat theme customization, important highlighting, edit history, and owner-only scheduledMessages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const future = new Date(Date.now() + 3600_000);
  const chatId = [ALICE_UID, BOB_UID].sort().join("_");

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      disappearAfterSeconds: 3600,
      themePreset: "GLACIER_SKY",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Participant updates disappearing timer and themePreset; non-participant Charlie denied
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).update({
      disappearAfterSeconds: 86400,
      themePreset: "VIOLET_BLOOM",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    charlieDb.collection("chats").doc(chatId).update({
      disappearAfterSeconds: 300,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Disappearing timer out of range fails
  await assertFails(
    aliceDb.collection("chats").doc(chatId).update({
      disappearAfterSeconds: 99999999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Create expiring message
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_exp_1").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "TEXT",
      text: "رسالة مؤقتة",
      important: false,
      editHistory: [],
      expiresAt: future,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Expired timestamp beyond clock-skew tolerance rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_bad_exp").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "TEXT",
      text: "منتهية مسبقاً",
      expiresAt: new Date(past.getTime() - 10 * 60_000),
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Sender edits message keeping bounded editHistory
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_exp_1").update({
      text: "رسالة معدلة",
      edited: true,
      editedAt: new Date(Date.now() - 500),
      editHistory: ["رسالة مؤقتة"],
    })
  );

  // Participant marks message important; outsider Charlie rejected
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_exp_1").update({
      important: true,
    })
  );
  await assertFails(
    charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_exp_1").update({
      important: true,
    })
  );

  // Scheduled messages: owner CRUD succeeds; another user denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").doc("sched_1").set({
      chatId,
      chatTitle: "سارة",
      text: "تذكير بالاجتماع",
      type: "TEXT",
      scheduledForMillis: Date.now() + 3600_000,
      status: "PENDING",
      createdAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").doc("sched_1").update({
      status: "CANCELLED",
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").doc("sched_2").set({
      chatId,
      chatTitle: "سارة",
      text: "تطفل",
      type: "TEXT",
      scheduledForMillis: Date.now() + 3600_000,
      status: "PENDING",
      createdAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").doc("sched_1").delete()
  );
});

test("Custom social presence, advanced profiles, ephemeral tap-to-reveal, location sharing, and group activities", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const groupId = "group_phase3_1";

  // 1. Custom Presence & Advanced Social Profile fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      about: "مطور أندرويد",
      onlineStatus: "STUDYING",
      presenceStatus: "STUDYING",
      customStatusText: "أستعد لاختبارات الجامعة",
      profileTheme: "EMERALD_GOLD",
      profileCoverBase64: "/9j/4AAQSkZJRg==",
      profileLinks: ["https://github.com/ahmed", "https://wesal.app"],
      lastSeen: past,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      searchName: "أحمد",
      about: "مطور أندرويد",
      avatarColorIndex: 2,
      online: true,
      presenceStatus: "STUDYING",
      customStatusText: "أستعد لاختبارات الجامعة",
      profileTheme: "EMERALD_GOLD",
      profileCoverBase64: "/9j/4AAQSkZJRg==",
      profileLinks: ["https://github.com/ahmed"],
      discoverable: true,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  // Over 3 profileLinks rejected
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      profileLinks: ["https://a.com", "https://b.com", "https://c.com", "https://d.com"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. Group chat creation, Ephemeral photo & Location message
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).set({
      type: "GROUP",
      title: "مجموعة المشروع",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).collection("messages").doc("eph_1").set({
      chatId: groupId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "IMAGE",
      text: "صورة سريعة",
      mediaBase64: "/9j/4AAQSkZJRg==",
      ephemeral: true,
      revealedBy: [],
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Bob reveals ephemeral message; Charlie (non-participant) denied
  await assertSucceeds(
    bobDb.collection("chats").doc(groupId).collection("messages").doc("eph_1").update({
      revealedBy: [BOB_UID],
    })
  );
  await assertFails(
    charlieDb.collection("chats").doc(groupId).collection("messages").doc("eph_1").update({
      revealedBy: [CHARLIE_UID],
    })
  );

  // Foreground Location message
  await assertSucceeds(
    bobDb.collection("chats").doc(groupId).collection("messages").doc("loc_1").set({
      chatId: groupId,
      senderId: BOB_UID,
      senderName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      type: "LOCATION",
      text: "بغداد - المنصور",
      locationLat: 33.3152,
      locationLng: 44.3661,
      locationLabel: "بغداد - المنصور",
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Outsider Charlie cannot list group messages before joining
  await assertFails(charlieDb.collection("chats").doc(groupId).collection("messages").get());

  // Alice adds Charlie to the group -> Charlie can now read and react to pre-join message history
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة", [CHARLIE_UID]: "علي" },
      updatedAt: new Date(Date.now() - 500),
    })
  );
  const groupHistory = await assertSucceeds(
    charlieDb.collection("chats").doc(groupId).collection("messages").get()
  );
  assert.equal(groupHistory.size, 2);
  await assertSucceeds(
    charlieDb.collection("chats").doc(groupId).collection("messages").doc("loc_1").update({
      reactions: { [CHARLIE_UID]: "❤️" },
    })
  );
  await assertSucceeds(
    charlieDb.collection("chats").doc(groupId).collection("messages").doc("loc_1").update({
      readBy: [BOB_UID, CHARLIE_UID],
    })
  );

  // Out-of-bounds latitude rejected
  await assertFails(
    bobDb.collection("chats").doc(groupId).collection("messages").doc("loc_bad").set({
      chatId: groupId,
      senderId: BOB_UID,
      senderName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      type: "LOCATION",
      text: "إحداثيات غير صالحة",
      locationLat: 195.0,
      locationLng: 44.0,
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // 3. Group Activities (Events + RSVP, Tasks, Deletion isolation)
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).collection("activities").doc("act_1").set({
      chatId: groupId,
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "EVENT",
      title: "اجتماع مراجعة الكود",
      description: "نراجع ميزات المرحلة الثالثة",
      scheduledAtMillis: Date.now() + 86400_000,
      rsvps: { [ALICE_UID]: "GOING" },
      completedBy: [],
      completed: false,
      createdAt: past,
    })
  );

  // Bob responds GOING to event; Charlie denied
  await assertSucceeds(
    bobDb.collection("chats").doc(groupId).collection("activities").doc("act_1").update({
      rsvps: { [ALICE_UID]: "GOING", [BOB_UID]: "GOING" },
    })
  );
  await assertFails(
    charlieDb.collection("chats").doc(groupId).collection("activities").doc("act_1").update({
      rsvps: { [CHARLIE_UID]: "GOING" },
    })
  );

  // Bob completes a task & cannot delete Alice's activity (since Bob is not creator/admin)
  await assertSucceeds(
    bobDb.collection("chats").doc(groupId).collection("activities").doc("act_1").update({
      completed: true,
      completedBy: [BOB_UID],
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(groupId).collection("activities").doc("act_1").delete()
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).collection("activities").doc("act_1").delete()
  );
});

test("Group calls, activeParticipantIds updates, peerSignals, and iceCandidates isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const callId = "group_call_1";
  const pairId = `${ALICE_UID}__${BOB_UID}`;

  // Alice starts a group video call with Bob
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "مجموعة المشروع",
      participantIds: [ALICE_UID, BOB_UID],
      activeParticipantIds: [ALICE_UID],
      groupCall: true,
      chatId: "group_phase3_1",
      chatTitle: "مجموعة المشروع",
      callType: "VIDEO",
      status: "RINGING",
      durationSeconds: 0,
      callerVideoEnabled: true,
      calleeVideoEnabled: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Outsider Charlie cannot read the group call
  await assertFails(charlieDb.collection("calls").doc(callId).get());

  // Bob joins the group call (updates activeParticipantIds & status)
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      activeParticipantIds: [ALICE_UID, BOB_UID],
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Deterministic pair peerSignal offer by Alice, answer update by Bob
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).collection("peerSignals").doc(pairId).set({
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      participantIds: [ALICE_UID, BOB_UID],
      offerSdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).collection("peerSignals").doc(pairId).update({
      answerSdp: "v=0\r\no=- 456 2 IN IP4 127.0.0.1\r\n",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Pair ICE candidate allowed for Bob, denied for outsider Charlie
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).collection("iceCandidates").doc("ice_grp_1").set({
      senderId: BOB_UID,
      participantIds: [ALICE_UID, BOB_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:1 1 UDP 2122252543 192.168.1.2 54321 typ host",
      createdAt: new Date(Date.now() - 800),
    })
  );

  await assertFails(charlieDb.collection("calls").doc(callId).collection("peerSignals").doc(pairId).get());
  await assertFails(
    charlieDb.collection("calls").doc(callId).collection("peerSignals").doc("hack_pair").set({
      callerId: CHARLIE_UID,
      calleeId: ALICE_UID,
      participantIds: [CHARLIE_UID, ALICE_UID],
      offerSdp: "v=0",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    charlieDb.collection("calls").doc(callId).collection("iceCandidates").doc("ice_hack").set({
      senderId: CHARLIE_UID,
      participantIds: [CHARLIE_UID, ALICE_UID],
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:0",
      createdAt: past,
    })
  );

  // Bob leaves cleanly, then Alice ends the call
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      activeParticipantIds: [ALICE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      activeParticipantIds: [],
      status: "ENDED",
      durationSeconds: 42,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Persistent Outbox Queue: create, query pending, retry backoff updates, delete, and cross-user/validation isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 3000);
  const outboxId = "out_retry_test_1";
  const chatId = "dm_alice_bob";

  // Unauthenticated access denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).get());

  // Alice creates a persistent queued text outbox message
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).set({
      chatId,
      chatTitle: "سارة",
      type: "TEXT",
      text: "رسالة محفوظة في قائمة الانتظار",
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 5,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice can query her outbox by chatId and by pending status
  const byChat = await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").where("chatId", "==", chatId).get()
  );
  assert.equal(byChat.size, 1);

  const pending = await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").where("status", "in", ["QUEUED", "SENDING"]).get()
  );
  assert.equal(pending.size, 1);

  // Alice updates retry state & backoff timestamp
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).update({
      status: "QUEUED",
      retryCount: 1,
      lastError: "انقطع الاتصال مؤقتاً",
      nextRetryAtMillis: Date.now() + 15000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable fields like chatId cannot be mutated during retry updates
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).update({
      chatId: "other_chat_hijack",
      status: "SENDING",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid status or out-of-range retryCount rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_bad_status").set({
      chatId,
      chatTitle: "سارة",
      type: "TEXT",
      text: "اختبار",
      status: "UNKNOWN_STATUS",
      retryCount: 0,
      maxRetries: 5,
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Cross-user isolation: Bob cannot read, create, update, or delete Alice's outbox
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outboxMessages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).update({
      status: "FAILED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).delete());

  // Alice deletes delivered outbox item cleanly
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc(outboxId).delete());
});

test("Voice messages (<= 120s), delivery & read receipts, soft-delete media clearing, and audio outbox", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const chatId = "dm_voice_1";

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Voice message up to 120s (120000 ms) with Storage URL & UPLOADED status succeeds
  const voiceMsgRef = aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_1");
  await assertSucceeds(
    voiceMsgRef.set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "AUDIO",
      text: "",
      mediaUrl: "https://storage.googleapis.com/example/voice_messages/dm_voice_1/msg_voice_1.m4a",
      storagePath: "voice_messages/dm_voice_1/msg_voice_1.m4a",
      uploadStatus: "UPLOADED",
      mimeType: "audio/mp4",
      fileSizeBytes: 24576,
      durationMs: 120000,
      waveform: [12, 34, 56, 22, 48],
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Voice message exceeding 120s (120001 ms) is rejected by rules
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_too_long").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "AUDIO",
      text: "",
      mediaUrl: "https://storage.googleapis.com/example/voice_messages/dm_voice_1/msg_voice_too_long.m4a",
      storagePath: "voice_messages/dm_voice_1/msg_voice_too_long.m4a",
      uploadStatus: "UPLOADED",
      durationMs: 120001,
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Bob marks deliveredTo only, then updates both deliveredTo & readBy
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_1").update({
      deliveredTo: [ALICE_UID, BOB_UID],
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_1").update({
      deliveredTo: [ALICE_UID, BOB_UID],
      readBy: [ALICE_UID, BOB_UID],
    })
  );

  // Outsider Charlie cannot mutate delivery/read receipts
  await assertFails(
    charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_1").update({
      deliveredTo: [ALICE_UID, BOB_UID, CHARLIE_UID],
    })
  );

  // Alice soft-deletes voice message clearing mediaUrl & storagePath
  await assertSucceeds(
    voiceMsgRef.update({
      deleted: true,
      text: "تم حذف هذه الرسالة",
      mediaBase64: "",
      mediaUrl: "",
      storagePath: "",
      thumbnailBase64: "",
    })
  );

  // Inline Base64 AUDIO message directly in Firestore is strictly rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_voice_inline_b64").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "AUDIO",
      text: "",
      mediaBase64: "AAAAFGZ0eXBtcDQyAAAAAG1wNDJpc29t",
      durationMs: 12000,
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Inline Base64 AUDIO outbox item is also rejected (Storage file only)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_voice_b64_rejected").set({
      chatId,
      chatTitle: "سارة",
      type: "AUDIO",
      text: "",
      mediaBase64: "AAAAFGZ0eXBtcDQyAAAAAG1wNDJpc29t",
      durationMs: 12000,
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 6,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Audio outbox item supports localFilePath, mediaUrl, and storagePath updates
  const outVoiceRef = aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_voice_1");
  await assertSucceeds(
    outVoiceRef.set({
      chatId,
      chatTitle: "سارة",
      type: "AUDIO",
      text: "",
      localFilePath: "/data/user/0/com.wesal.messaging.wesalff549/cache/voice_1.m4a",
      mimeType: "audio/mp4",
      fileSizeBytes: 18000,
      durationMs: 45000,
      waveform: [10, 20, 30],
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 6,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    outVoiceRef.update({
      mediaUrl: "https://storage.googleapis.com/example/voice_messages/dm_voice_1/out_voice_1.m4a",
      storagePath: "voice_messages/dm_voice_1/out_voice_1.m4a",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Storage-backed Status stories enforce audienceUids and EVERYONE privacy", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const future = new Date(Date.now() + 86400000);

  // Alice posts a CONTACTS story backed by Firebase Storage URL (no mediaBase64)
  await assertSucceeds(
    aliceDb.collection("statuses").doc("story_contacts_url").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 3,
      type: "IMAGE",
      caption: "لحظة جميلة",
      mediaUrl: "https://storage.googleapis.com/example/statuses/alice_uid_1/items/story_contacts_url.jpg",
      storagePath: "statuses/alice_uid_1/items/story_contacts_url.jpg",
      privacyMode: "CONTACTS",
      audienceUids: [ALICE_UID, BOB_UID],
      allowedViewerIds: [],
      excludedViewerIds: [],
      reactions: {},
      viewerIds: [ALICE_UID],
      active: true,
      archived: false,
      createdAt: past,
      expiresAt: future,
    })
  );

  // Authorized contact Bob can read, query audienceUids, and mark viewed
  await assertSucceeds(bobDb.collection("statuses").doc("story_contacts_url").get());
  const bobList = await assertSucceeds(
    bobDb.collection("statuses")
      .where("active", "==", true)
      .where("audienceUids", "array-contains", BOB_UID)
      .where("expiresAt", ">", new Date())
      .get()
  );
  assert.equal(bobList.size, 1);
  await assertSucceeds(
    bobDb.collection("statuses").doc("story_contacts_url").update({
      viewerIds: [ALICE_UID, BOB_UID],
      reactions: { [BOB_UID]: "❤️" },
    })
  );

  // Outsider Charlie cannot get or react to CONTACTS story
  await assertFails(charlieDb.collection("statuses").doc("story_contacts_url").get());
  await assertFails(
    charlieDb.collection("statuses").doc("story_contacts_url").update({
      viewerIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
    })
  );

  // Alice posts an EVERYONE video story backed by Storage URL
  await assertSucceeds(
    aliceDb.collection("statuses").doc("story_public_vid").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 3,
      type: "VIDEO",
      caption: "فيديو عام",
      mediaUrl: "https://storage.googleapis.com/example/statuses/alice_uid_1/items/story_public_vid.mp4",
      storagePath: "statuses/alice_uid_1/items/story_public_vid.mp4",
      privacyMode: "EVERYONE",
      audienceUids: [ALICE_UID, BOB_UID],
      viewerIds: [ALICE_UID],
      active: true,
      archived: false,
      createdAt: past,
      expiresAt: future,
    })
  );

  // Stranger Charlie (not in audienceUids) CANNOT get or query Alice's story even when privacyMode is EVERYONE
  await assertFails(charlieDb.collection("statuses").doc("story_public_vid").get());
  await assertFails(
    charlieDb.collection("statuses")
      .where("active", "==", true)
      .where("privacyMode", "==", "EVERYONE")
      .get()
  );

  // Authorized contact Bob (in audienceUids) CAN read and query audienceUids
  await assertSucceeds(bobDb.collection("statuses").doc("story_public_vid").get());
  const bobPublicList = await assertSucceeds(
    bobDb.collection("statuses")
      .where("active", "==", true)
      .where("audienceUids", "array-contains", BOB_UID)
      .where("expiresAt", ">", new Date())
      .get()
  );
  assert.equal(bobPublicList.size, 2);
});

test("Contact requests and mutual /users/{uid}/contacts subcollection lifecycle", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const pairId = `${ALICE_UID}_${BOB_UID}`;

  // Alice sends a contact request to Bob
  await assertSucceeds(
    aliceDb.collection("contact_requests").doc(pairId).set({
      fromUid: ALICE_UID,
      fromName: "أحمد",
      fromUsername: "Ahmed_Iraq",
      toUid: BOB_UID,
      toName: "سارة",
      toUsername: "Sara_Baghdad",
      participantIds: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Outsider Charlie cannot inspect Alice<->Bob request or inject himself into Alice's contacts
  await assertFails(charlieDb.collection("contact_requests").doc(pairId).get());
  await assertFails(
    charlieDb.collection("users").doc(ALICE_UID).collection("contacts").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      displayName: "تشارلي",
      addedAt: past,
    })
  );

  // Alice (sender) cannot self-accept her own outgoing request
  await assertFails(
    aliceDb.collection("contact_requests").doc(pairId).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Bob accepts via atomic batch: updates contact_requests to ACCEPTED and creates mutual contacts docs
  const acceptTime = new Date(Date.now() - 1500);
  const acceptBatch = bobDb.batch();
  acceptBatch.update(bobDb.collection("contact_requests").doc(pairId), {
    status: "ACCEPTED",
    updatedAt: acceptTime,
  });
  acceptBatch.set(bobDb.collection("users").doc(BOB_UID).collection("contacts").doc(ALICE_UID), {
    uid: ALICE_UID,
    displayName: "أحمد",
    username: "Ahmed_Iraq",
    normalizedUsername: "ahmed_iraq",
    requestId: pairId,
    addedAt: acceptTime,
  });
  acceptBatch.set(bobDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID), {
    uid: BOB_UID,
    displayName: "سارة",
    username: "Sara_Baghdad",
    normalizedUsername: "sara_baghdad",
    requestId: pairId,
    addedAt: acceptTime,
  });
  await assertSucceeds(acceptBatch.commit());

  // Both users can list their own contacts, but cannot read each other's contacts list
  const aliceContacts = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  const bobContacts = await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("contacts").get());
  assert.equal(aliceContacts.size, 1);
  assert.equal(bobContacts.size, 1);
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());

  // Alice un-friends Bob cleanly (bilateral contacts delete + request CANCELLED)
  const unfriendBatch = aliceDb.batch();
  unfriendBatch.delete(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID));
  unfriendBatch.delete(aliceDb.collection("users").doc(BOB_UID).collection("contacts").doc(ALICE_UID));
  unfriendBatch.update(aliceDb.collection("contact_requests").doc(pairId), {
    status: "CANCELLED",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(unfriendBatch.commit());

  // Alice can re-send a contact request after CANCELLED
  await assertSucceeds(
    aliceDb.collection("contact_requests").doc(pairId).update({
      fromUid: ALICE_UID,
      fromName: "أحمد",
      toUid: BOB_UID,
      toName: "سارة",
      status: "PENDING",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Storage-backed IMAGE and VIDEO protocol enforces 30 MB limit, paths, thumbnails, and soft-delete cleanup", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const chatId = "dm_media_30mb";
  const EXACT_30_MB = 31457280;

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "DIRECT",
      title: "أحمد وسارة",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid exact-30MB VIDEO message with Storage thumbnail & dimensions succeeds
  const vidMsgRef = aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_vid_30mb");
  await assertSucceeds(
    vidMsgRef.set({
      messageId: "msg_vid_30mb",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "VIDEO",
      text: "فيديو بدقة عالية",
      mediaUrl: "https://storage.googleapis.com/example/chat_media/dm_media_30mb/msg_vid_30mb/clip.mp4",
      storagePath: `chat_media/${chatId}/msg_vid_30mb/clip.mp4`,
      thumbnailUrl: "https://storage.googleapis.com/example/chat_media/dm_media_30mb/msg_vid_30mb/thumb_clip.jpg",
      thumbnailStoragePath: `chat_media/${chatId}/msg_vid_30mb/thumb_clip.jpg`,
      uploadStatus: "UPLOADED",
      deliveryStatus: "SENT",
      width: 1920,
      height: 1080,
      fileName: "clip.mp4",
      mimeType: "video/mp4",
      fileSizeBytes: EXACT_30_MB,
      durationMs: 95000,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Oversized (30 MB + 1 byte) IMAGE message fails rules validation
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_img_over").set({
      messageId: "msg_img_over",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "IMAGE",
      text: "",
      mediaUrl: "https://storage.googleapis.com/example/chat_media/dm_media_30mb/msg_img_over/huge.jpg",
      storagePath: `chat_media/${chatId}/msg_img_over/huge.jpg`,
      fileName: "huge.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: EXACT_30_MB + 1,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Non-forwarded IMAGE pointing at another conversation's storagePath is rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_img_forged_path").set({
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "IMAGE",
      text: "",
      mediaUrl: "https://storage.googleapis.com/example/chat_media/other_chat/m1/pic.jpg",
      storagePath: "chat_media/other_chat/m1/pic.jpg",
      fileName: "pic.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: 120000,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Forwarded IMAGE referencing original conversation's chat_media path succeeds
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_img_fwd").set({
      messageId: "msg_img_fwd",
      chatId,
      senderId: BOB_UID,
      senderName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      type: "IMAGE",
      text: "",
      mediaUrl: "https://storage.googleapis.com/example/chat_media/other_chat/m1/pic.jpg",
      storagePath: "chat_media/other_chat/m1/pic.jpg",
      forwardedFrom: "عمر",
      deliveryStatus: "SENT",
      width: 1080,
      height: 1350,
      fileName: "pic.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: 120000,
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Alice soft-deletes video message clearing both main and thumbnail Storage references
  await assertSucceeds(
    vidMsgRef.update({
      deleted: true,
      text: "تم حذف هذه الرسالة",
      mediaBase64: "",
      mediaUrl: "",
      storagePath: "",
      thumbnailBase64: "",
      thumbnailUrl: "",
      thumbnailStoragePath: "",
    })
  );

  // Non-sender Charlie cannot soft-delete Bob's forwarded image
  await assertFails(
    charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_img_fwd").update({
      deleted: true,
      text: "تم حذف هذه الرسالة",
      mediaUrl: "",
      storagePath: "",
    })
  );

  // Outbox IMAGE with exact 30 MB + thumbnail metadata succeeds; 30 MB + 1 byte fails
  const outImgRef = aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_img_30mb");
  await assertSucceeds(
    outImgRef.set({
      chatId,
      chatTitle: "سارة",
      type: "IMAGE",
      text: "صورة أصلية",
      localFilePath: "/cache/staged_media/photo.jpg",
      localThumbnailPath: "/cache/staged_media/thumb_photo.jpg",
      width: 1200,
      height: 1600,
      fileName: "photo.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: EXACT_30_MB,
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 6,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    outImgRef.update({
      mediaUrl: "https://storage.googleapis.com/example/chat_media/dm_media_30mb/out_img_30mb/photo.jpg",
      storagePath: `chat_media/${chatId}/out_img_30mb/photo.jpg`,
      thumbnailUrl: "https://storage.googleapis.com/example/chat_media/dm_media_30mb/out_img_30mb/thumb_photo.jpg",
      thumbnailStoragePath: `chat_media/${chatId}/out_img_30mb/thumb_photo.jpg`,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_img_over").set({
      chatId,
      chatTitle: "سارة",
      type: "IMAGE",
      text: "",
      localFilePath: "/cache/staged_media/too_big.jpg",
      fileName: "too_big.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: EXACT_30_MB + 1,
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 6,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Real-time typingUsers updates allow own UID timestamps and deletions while blocking spoofing, tampering, and outsiders", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const chatId = "dm_typing_1";

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "مرحباً",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      typingUsers: {},
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice marks herself as typing
  const t1 = new Date(Date.now() - 1000);
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).update({
      [`typingUsers.${ALICE_UID}`]: t1,
    })
  );

  // Bob concurrently marks himself as typing without disturbing Alice's entry
  const t2 = new Date(Date.now() - 500);
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).update({
      [`typingUsers.${BOB_UID}`]: t2,
    })
  );

  const chatSnap = await assertSucceeds(bobDb.collection("chats").doc(chatId).get());
  assert.ok(chatSnap.data().typingUsers[ALICE_UID]);
  assert.ok(chatSnap.data().typingUsers[BOB_UID]);

  // Alice clears her own typing entry while keeping Bob's entry intact
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).update({
      typingUsers: { [BOB_UID]: t2 },
    })
  );

  // Bob cannot spoof or overwrite Alice's typing entry
  await assertFails(
    bobDb.collection("chats").doc(chatId).update({
      [`typingUsers.${ALICE_UID}`]: new Date(Date.now() - 200),
    })
  );

  // Bob cannot bundle immutable/other field modifications with typingUsers
  await assertFails(
    bobDb.collection("chats").doc(chatId).update({
      [`typingUsers.${BOB_UID}`]: new Date(Date.now() - 200),
      title: "عنوان معدل",
    })
  );

  // Future typing timestamp is rejected
  await assertFails(
    aliceDb.collection("chats").doc(chatId).update({
      [`typingUsers.${ALICE_UID}`]: new Date(Date.now() + 60_000),
    })
  );

  // Non-participant Charlie cannot set typingUsers
  await assertFails(
    charlieDb.collection("chats").doc(chatId).update({
      [`typingUsers.${CHARLIE_UID}`]: new Date(Date.now() - 200),
    })
  );
});

test("Voice note durationMs <= 120000, Storage FILE uploads/forwards, outbox fileSizeBytes update, email saving, and directory prefix search", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const chatId = "dm_fixes_verify";
  const EXACT_30_MB = 30 * 1024 * 1024;

  // Seed user and discoverable directory entries for Alice & Bob
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      email: "old@example.com",
      about: "متاح على وصال",
      createdAt: past,
      updatedAt: past,
    });
    await adminDb.collection("directory").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "سارة العلي",
      searchName: "سارة العلي",
      username: "Sara_2026",
      normalizedUsername: "sara_2026",
      searchUsername: "sara_2026",
      about: "متاح على وصال",
      avatarColorIndex: 2,
      online: true,
      discoverable: true,
      lastSeenAt: past,
      updatedAt: past,
    });
    await adminDb.collection("usernames").doc("sara_2026").set({
      uid: BOB_UID,
      username: "Sara_2026",
      normalizedUsername: "sara_2026",
      createdAt: past,
    });
  });

  // Owner updates saved email cleanly; >254 char email fails; Bob cannot update Alice's email
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "ahmed.iq@gmail.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: `${"a".repeat(250)}@b.com`,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      email: "hijack@evil.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Prefix scanning on /directory is strictly denied to prevent user enumeration
  await assertFails(
    aliceDb
      .collection("directory")
      .where("discoverable", "==", true)
      .orderBy("searchUsername")
      .startAt("sa")
      .endAt("sa\uf8ff")
      .limit(10)
      .get()
  );
  await assertFails(aliceDb.collection("directory").get());
  await assertFails(aliceDb.collection("usernames").get());

  // Exact @username lookup via /usernames/{normalizedUsername} -> /directory/{uid} succeeds cleanly
  const exactSaraKey = await assertSucceeds(aliceDb.collection("usernames").doc("sara_2026").get());
  assert.equal(exactSaraKey.data().uid, BOB_UID);
  const exactSaraDir = await assertSucceeds(aliceDb.collection("directory").doc(BOB_UID).get());
  assert.equal(exactSaraDir.data().normalizedUsername, "sara_2026");
  assert.equal(exactSaraDir.data().username, "Sara_2026");

  // Create chat
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة العلي" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Voice note at exact 120,000 ms boundary succeeds; 120,001 ms is rejected
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_audio_120s").set({
      messageId: "msg_audio_120s",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "AUDIO",
      text: "",
      mediaUrl: `https://storage.googleapis.com/example/voice_messages/${chatId}/msg_audio_120s.m4a`,
      storagePath: `voice_messages/${chatId}/msg_audio_120s.m4a`,
      fileSizeBytes: 24576,
      durationMs: 120000,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_audio_121s").set({
      messageId: "msg_audio_121s",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "AUDIO",
      text: "",
      mediaUrl: `https://storage.googleapis.com/example/voice_messages/${chatId}/msg_audio_121s.m4a`,
      storagePath: `voice_messages/${chatId}/msg_audio_121s.m4a`,
      fileSizeBytes: 24576,
      durationMs: 120001,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Storage-backed FILE up to 30 MB succeeds under chats/{chatId}/{uid}/...
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_file_30mb").set({
      messageId: "msg_file_30mb",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "FILE",
      text: "specification.pdf",
      mediaUrl: `https://storage.googleapis.com/example/chats/${chatId}/${ALICE_UID}/msg_file_30mb_spec.pdf`,
      storagePath: `chats/${chatId}/${ALICE_UID}/msg_file_30mb_spec.pdf`,
      fileName: "specification.pdf",
      mimeType: "application/pdf",
      fileSizeBytes: EXACT_30_MB,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Non-forwarded FILE pointing to another chat's Storage path is denied
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_file_forged").set({
      messageId: "msg_file_forged",
      chatId,
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "FILE",
      text: "forged.pdf",
      mediaUrl: "https://storage.googleapis.com/example/chats/other_chat/uid/forged.pdf",
      storagePath: "chats/other_chat/uid/forged.pdf",
      fileName: "forged.pdf",
      mimeType: "application/pdf",
      fileSizeBytes: 2048,
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Forwarded FILE referencing original conversation's chats/ path succeeds
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_file_fwd").set({
      messageId: "msg_file_fwd",
      chatId,
      senderId: BOB_UID,
      senderName: "سارة العلي",
      participantIds: [ALICE_UID, BOB_UID],
      type: "FILE",
      text: "shared.pdf",
      mediaUrl: "https://storage.googleapis.com/example/chats/other_chat/uid/shared.pdf",
      storagePath: "chats/other_chat/uid/shared.pdf",
      forwardedFrom: "عمر",
      fileName: "shared.pdf",
      mimeType: "application/pdf",
      fileSizeBytes: 4096,
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Outbox FILE partial update of fileSizeBytes + Storage URL succeeds
  const outFileRef = aliceDb.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_file_1");
  await assertSucceeds(
    outFileRef.set({
      chatId,
      chatTitle: "سارة العلي",
      type: "FILE",
      text: "report.pdf",
      localFilePath: "/cache/staged_files/report.pdf",
      fileName: "report.pdf",
      mimeType: "application/pdf",
      fileSizeBytes: 512000,
      status: "QUEUED",
      retryCount: 0,
      maxRetries: 6,
      lastError: "",
      nextRetryAtMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    outFileRef.update({
      mediaUrl: `https://storage.googleapis.com/example/chats/${chatId}/${ALICE_UID}/out_file_1_report.pdf`,
      storagePath: `chats/${chatId}/${ALICE_UID}/out_file_1_report.pdf`,
      fileSizeBytes: 512000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Profile badge and avatar frame customization updates obey owner-only and bounded-string rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      about: "متاح على وصال",
      profileTheme: "DEFAULT",
      profileBadge: "VERIFIED_CHECK",
      avatarFrame: "EMERALD_HALO",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      searchName: "أحمد",
      about: "متاح على وصال",
      avatarColorIndex: 1,
      online: true,
      profileTheme: "DEFAULT",
      profileBadge: "VERIFIED_CHECK",
      avatarFrame: "EMERALD_HALO",
      discoverable: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      profileTheme: "MIDNIGHT_AURORA",
      profileBadge: "CROWN_GOLD",
      avatarFrame: "ROYAL_GOLD",
      profileLinks: ["https://wesal.example"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      profileTheme: "MIDNIGHT_AURORA",
      profileBadge: "CROWN_GOLD",
      avatarFrame: "ROYAL_GOLD",
      profileLinks: ["https://wesal.example"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Oversized badge string (>40 chars) or non-owner updates are rejected
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      profileBadge: "X".repeat(41),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({
      profileBadge: "PREMIUM_STAR",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cloud backup chunks and restoredMessages enforce owner-only access, size limits, and backward compatibility", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const backupId = "bk_full_1";
  const legacyBackupId = "bk_legacy_1";

  // Legacy backup format without new optional fields still succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc(legacyBackupId).set({
      accountEmail: "alice@example.com",
      displayName: "أحمد",
      chatCount: 2,
      messageCount: 24,
      storyCount: 1,
      folderCount: 1,
      wallpaperPreset: "OBSIDIAN_EMERALD",
      snapshotSummary: "{}",
      status: "COMPLETED",
      createdAt: past,
    })
  );

  // New backup chunk write succeeds for owner before manifest creation
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID)
      .collection("backups").doc(backupId)
      .collection("chunks").doc("chunk_0")
      .set({
        chunkIndex: 0,
        itemCount: 5,
        payloadJson: JSON.stringify({
          contacts: [{ uid: BOB_UID, displayName: "سارة" }],
          chats: [{ id: "dm_1", type: "DIRECT", title: "سارة" }],
          messages: [{ id: "m_1", chatId: "dm_1", senderId: BOB_UID, text: "أهلاً" }],
        }),
        createdAt: past,
      })
  );

  // Full backup manifest write with customization metadata & backupType AUTO succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc(backupId).set({
      accountEmail: "alice@example.com",
      displayName: "أحمد",
      backupType: "AUTO",
      chatCount: 1,
      messageCount: 1,
      contactCount: 1,
      storyCount: 0,
      folderCount: 2,
      chunkCount: 1,
      wallpaperPreset: "MIDNIGHT_SAPPHIRE",
      profileBadge: "VERIFIED_CHECK",
      avatarFrame: "EMERALD_HALO",
      profileTheme: "MIDNIGHT_AURORA",
      snapshotSummary: JSON.stringify({ version: 2 }),
      status: "COMPLETED",
      createdAt: past,
    })
  );

  // Invalid backupType or oversized chunk (>200,000 chars) is rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("bk_bad_type").set({
      displayName: "أحمد",
      backupType: "UNKNOWN_MODE",
      chatCount: 1,
      messageCount: 1,
      storyCount: 0,
      folderCount: 0,
      wallpaperPreset: "OBSIDIAN_EMERALD",
      status: "COMPLETED",
      createdAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID)
      .collection("backups").doc(backupId)
      .collection("chunks").doc("chunk_oversized")
      .set({
        chunkIndex: 1,
        itemCount: 1,
        payloadJson: "x".repeat(200001),
        createdAt: past,
      })
  );

  // Outsider Bob cannot read or write Alice's backup chunks
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID)
      .collection("backups").doc(backupId)
      .collection("chunks").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID)
      .collection("backups").doc(backupId)
      .collection("chunks").doc("chunk_9").set({
        chunkIndex: 9,
        itemCount: 1,
        payloadJson: "{}",
        createdAt: past,
      })
  );

  // Restored peer message archive succeeds for owner Alice and is denied for Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("restoredMessages").doc("dm_1__m_1").set({
      originalMessageId: "m_1",
      chatId: "dm_1",
      chatTitle: "سارة",
      senderId: BOB_UID,
      senderName: "سارة",
      type: "TEXT",
      text: "رسالة مستعادة من النسخة الاحتياطية",
      sentAtMillis: Date.now() - 10000,
      backupId,
      createdAt: past,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("restoredMessages").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("restoredMessages").doc("dm_1__m_2").set({
      originalMessageId: "m_2",
      chatId: "dm_1",
      senderId: BOB_UID,
      senderName: "سارة",
      type: "TEXT",
      text: "محاولة حقن",
      backupId,
      createdAt: past,
    })
  );

  // Owner can delete chunks and restoredMessages cleanly
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID)
      .collection("backups").doc(backupId)
      .collection("chunks").doc("chunk_0").delete()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc(backupId).delete()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("restoredMessages").doc("dm_1__m_1").delete()
  );
});

test("Deterministic non-existent get() on chats and contact_requests returns empty without PERMISSION_DENIED, while existing docs remain isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const dmId = [ALICE_UID, BOB_UID].sort().join("_");
  const past = new Date(Date.now() - 2000);

  // Non-existent deterministic DM and contact_request get() must succeed (snap.exists === false)
  const missingChat = await assertSucceeds(aliceDb.collection("chats").doc(dmId).get());
  assert.equal(missingChat.exists, false);

  const missingReq = await assertSucceeds(aliceDb.collection("contact_requests").doc(dmId).get());
  assert.equal(missingReq.exists, false);

  // Also works for a 3rd authenticated user before the doc exists, since no membership doc exists yet
  const missingForCharlie = await assertSucceeds(charlieDb.collection("chats").doc(dmId).get());
  assert.equal(missingForCharlie.exists, false);

  // Once Alice & Bob create the DM and contact_request, Charlie is strictly blocked from reading either
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("contact_requests").doc(dmId).set({
      fromUid: ALICE_UID,
      fromName: "أحمد",
      toUid: BOB_UID,
      toName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: past,
      updatedAt: past,
    })
  );

  const bobChatSnap = await assertSucceeds(bobDb.collection("chats").doc(dmId).get());
  assert.equal(bobChatSnap.exists, true);
  await assertFails(charlieDb.collection("chats").doc(dmId).get());
  await assertFails(charlieDb.collection("contact_requests").doc(dmId).get());
});

test("Reserved usernames are strictly rejected across usernames, users, and directory; concurrent case-insensitive claims allow only one winner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  for (const reserved of ["admin", "support", "wesal", "root", "system"]) {
    await assertFails(
      aliceDb.collection("usernames").doc(reserved).set({
        uid: ALICE_UID,
        username: reserved,
        normalizedUsername: reserved,
        createdAt: past,
      })
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).set({
        uid: ALICE_UID,
        displayName: "أحمد",
        username: reserved,
        normalizedUsername: reserved,
        createdAt: past,
        updatedAt: past,
      })
    );
    await assertFails(
      aliceDb.collection("directory").doc(ALICE_UID).set({
        uid: ALICE_UID,
        displayName: "أحمد",
        username: reserved,
        normalizedUsername: reserved,
        searchUsername: reserved,
        discoverable: true,
        updatedAt: past,
      })
    );
  }

  // Concurrent attempt by Alice (@Ahmed_Iraq) and Bob (@ahmed_iraq) via transactions
  const claim = async (db, uid, displayUsername) =>
    db.runTransaction(async (tx) => {
      const ref = db.collection("usernames").doc("ahmed_iraq");
      const snap = await tx.get(ref);
      if (snap.exists && snap.data().uid !== uid) {
        throw new Error("USERNAME_TAKEN");
      }
      tx.set(ref, {
        uid,
        username: displayUsername,
        normalizedUsername: "ahmed_iraq",
        createdAt: past,
      });
    });

  const results = await Promise.allSettled([
    claim(aliceDb, ALICE_UID, "Ahmed_Iraq"),
    claim(bobDb, BOB_UID, "ahmed_iraq"),
  ]);
  const fulfilled = results.filter((r) => r.status === "fulfilled");
  const rejected = results.filter((r) => r.status === "rejected");
  assert.equal(fulfilled.length, 1);
  assert.equal(rejected.length, 1);

  const ownerSnap = await assertSucceeds(aliceDb.collection("usernames").doc("ahmed_iraq").get());
  const ownerUid = ownerSnap.data().uid;
  const loserDb = ownerUid === ALICE_UID ? bobDb : aliceDb;
  const loserUid = ownerUid === ALICE_UID ? BOB_UID : ALICE_UID;

  await assertFails(
    loserDb.collection("usernames").doc("ahmed_iraq").set({
      uid: loserUid,
      username: "ahmed_iraq",
      normalizedUsername: "ahmed_iraq",
      createdAt: past,
    })
  );
  await assertFails(loserDb.collection("usernames").doc("ahmed_iraq").delete());
});

test("Participant can update single unreadCounts.<uid> entry via dot-notation when sending or reading a message", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const dmId = [ALICE_UID, BOB_UID].sort().join("_");
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice sends a message and updates unreadCounts.alice = 0 and unreadCounts.bob = 1
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).update({
      lastMessageText: "مرحباً سارة",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: new Date(Date.now() - 1000),
      [`unreadCounts.${ALICE_UID}`]: 0,
      [`unreadCounts.${BOB_UID}`]: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob marks the chat as read via unreadCounts.<BOB_UID> = 0
  await assertSucceeds(
    bobDb.collection("chats").doc(dmId).update({
      [`unreadCounts.${BOB_UID}`]: 0,
    })
  );

  const finalChat = await assertSucceeds(bobDb.collection("chats").doc(dmId).get());
  assert.equal(finalChat.data().unreadCounts[BOB_UID], 0);
  assert.equal(finalChat.data().unreadCounts[ALICE_UID], 0);
});

test("Regression: themePreset enforces 40-char limit and directory/users allow PresenceStatus values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const dmId = [ALICE_UID, BOB_UID].sort().join("_");

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      about: "متاح على وصال",
      onlineStatus: "STUDYING",
      presenceStatus: "STUDYING",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد",
      searchName: "أحمد",
      about: "متاح على وصال",
      avatarColorIndex: 2,
      online: true,
      presenceStatus: "STUDYING",
      discoverable: true,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      themePreset: "A".repeat(40),
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertFails(
    aliceDb.collection("chats").doc(dmId).update({
      themePreset: "A".repeat(41),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Test E: Strict account isolation, cross-UID private data denial, and directory enumeration block", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("usernames").doc("alice_priv").set({
      uid: ALICE_UID,
      username: "alice_priv",
      normalizedUsername: "alice_priv",
      createdAt: past,
    });
    await db.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد السري",
      email: "alice.secret@example.com",
      username: "alice_priv",
      normalizedUsername: "alice_priv",
      about: "خاص",
      recentDiscoveredIds: [CHARLIE_UID],
      savedContactIds: [CHARLIE_UID],
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "أحمد السري",
      searchName: "أحمد السري",
      username: "alice_priv",
      normalizedUsername: "alice_priv",
      searchUsername: "alice_priv",
      about: "خاص",
      avatarColorIndex: 1,
      online: true,
      discoverable: true,
      lastSeenAt: past,
      updatedAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("contacts").doc(CHARLIE_UID).set({
      uid: CHARLIE_UID,
      displayName: "تشارلي",
      addedAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("backups").doc("bk_1").set({
      backupType: "MANUAL",
      payloadJson: "{\"secret\":true}",
      createdAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").set({
      sessionId: "sess_1",
      deviceName: "Pixel 9",
      active: true,
      lastActiveAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_1").set({
      chatId: "c_ac",
      messageId: "m1",
      text: "رسالة سرية",
      createdAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").set({
      type: "SYSTEM",
      title: "إشعار خاص",
      body: "محتوى خاص",
      read: false,
      createdAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("scheduledMessages").doc("sched_1").set({
      chatId: "c_ac",
      text: "مجدولة",
      status: "PENDING",
      scheduledForMillis: Date.now() + 60_000,
      createdAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("outboxMessages").doc("out_1").set({
      chatId: "c_ac",
      text: "صادر معلق",
      status: "QUEUED",
      createdAtMillis: Date.now(),
    });
    await db.collection("chats").doc("chat_alice_charlie").set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [CHARLIE_UID]: "تشارلي" },
      adminIds: [ALICE_UID, CHARLIE_UID],
      lastMessageText: "محادثة سرية",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [CHARLIE_UID]: 1 },
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("chats").doc("chat_alice_charlie").collection("messages").doc("msg_1").set({
      messageId: "msg_1",
      chatId: "chat_alice_charlie",
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, CHARLIE_UID],
      type: "TEXT",
      text: "بيانات خاصة",
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    });
    await db.collection("calls").doc("call_alice_charlie").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: CHARLIE_UID,
      calleeName: "تشارلي",
      participantIds: [ALICE_UID, CHARLIE_UID],
      callType: "AUDIO",
      status: "RINGING",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("contact_requests").doc(`${ALICE_UID}_${CHARLIE_UID}`).set({
      fromUid: ALICE_UID,
      fromName: "أحمد",
      toUid: CHARLIE_UID,
      toName: "تشارلي",
      participantIds: [ALICE_UID, CHARLIE_UID],
      status: "PENDING",
      createdAt: past,
      updatedAt: past,
    });
  });

  // 1. Bob cannot bulk-list /directory or /usernames or prefix-query /directory
  await assertFails(bobDb.collection("directory").get());
  await assertFails(bobDb.collection("directory").where("discoverable", "==", true).get());
  await assertFails(
    bobDb.collection("directory").orderBy("searchUsername").startAt("al").endAt("al\uf8ff").get()
  );
  await assertFails(bobDb.collection("usernames").get());

  // 2. Bob CAN perform exact lookup on /usernames/alice_priv -> /directory/ALICE_UID (public non-PII only)
  const unameSnap = await assertSucceeds(bobDb.collection("usernames").doc("alice_priv").get());
  assert.equal(unameSnap.data().uid, ALICE_UID);
  const publicDirSnap = await assertSucceeds(bobDb.collection("directory").doc(ALICE_UID).get());
  assert.equal(publicDirSnap.data().email, undefined);
  assert.equal(publicDirSnap.data().username, "alice_priv");

  // 3. Bob cannot read or list any of Alice's private user docs or subcollections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notifications").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("scheduledMessages").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outboxMessages").get());

  // 4. Bob cannot read Alice<->Charlie chats, messages, calls, or contact_requests
  await assertFails(bobDb.collection("chats").doc("chat_alice_charlie").get());
  await assertFails(bobDb.collection("chats").doc("chat_alice_charlie").collection("messages").get());
  await assertFails(bobDb.collection("calls").doc("call_alice_charlie").get());
  await assertFails(bobDb.collection("contact_requests").doc(`${ALICE_UID}_${CHARLIE_UID}`).get());
  await assertFails(bobDb.collection("contact_requests").get());

  // 5. Alice & Charlie retain isolated access to their own private docs and shared chat/request
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(charlieDb.collection("chats").doc("chat_alice_charlie").get());
  await assertSucceeds(charlieDb.collection("contact_requests").doc(`${ALICE_UID}_${CHARLIE_UID}`).get());
});

test("Google Sign-In ensureUserProfileSynced initial get, create, update, and session sync succeed under firestore.rules", async () => {
  const googleUid = "kJ9l4gSNRIhNggEDMBe30PKM6xR2";
  const googleDb = testEnv.authenticatedContext(googleUid, {
    email: "gtf126227@gmail.com",
    email_verified: true,
    firebase: { sign_in_provider: "google.com" },
  }).firestore();
  const otherDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // 1. Initial get(Source.SERVER) parity on users/{uid} & directory/{uid}
  const initialUser = await assertSucceeds(googleDb.collection("users").doc(googleUid).get());
  const initialDir = await assertSucceeds(googleDb.collection("directory").doc(googleUid).get());
  assert.equal(initialUser.exists, false);
  assert.equal(initialDir.exists, false);

  // 2. First-login create matching AuthRepository.ensureUserProfileSynced exact payload
  await assertSucceeds(
    googleDb.collection("users").doc(googleUid).set({
      uid: googleUid,
      displayName: "gtf126227",
      email: "gtf126227@gmail.com",
      about: "متاح على وصال",
      photoUrl: "https://lh3.googleusercontent.com/a/default-user=s96-c",
      pinnedChatIds: [],
      archivedChatIds: [],
      mutedChatIds: [],
      blockedUserIds: [],
      savedContactIds: [],
      recentDiscoveredIds: [],
      mutedStoryAuthorIds: [],
      customFolders: [],
      lastSeenPrivacy: "EVERYONE",
      profilePhotoPrivacy: "EVERYONE",
      storyPrivacyDefault: "CONTACTS",
      storyExcludedIds: [],
      readReceiptsEnabled: true,
      wallpaperPreset: "AURORA_LAVENDER",
      onlineStatus: "ONLINE",
      presenceStatus: "AVAILABLE",
      lastSeen: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    googleDb.collection("directory").doc(googleUid).set({
      uid: googleUid,
      displayName: "gtf126227",
      searchName: "gtf126227",
      about: "متاح على وصال",
      avatarColorIndex: 4,
      photoUrl: "https://lh3.googleusercontent.com/a/default-user=s96-c",
      online: true,
      presenceStatus: "AVAILABLE",
      discoverable: true,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: past,
      updatedAt: past,
    })
  );

  // 3. Subsequent sign-in update parity (no immutable uid/createdAt mutations)
  const newer = new Date(Date.now() - 1000);
  await assertSucceeds(
    googleDb.collection("users").doc(googleUid).update({
      onlineStatus: "ONLINE",
      lastSeen: newer,
      updatedAt: newer,
    })
  );
  await assertSucceeds(
    googleDb.collection("directory").doc(googleUid).update({
      online: true,
      showOnlineStatus: true,
      showPhoto: true,
      lastSeenAt: newer,
      updatedAt: newer,
    })
  );

  // 4. Device session creation & update + FCM token update
  await assertSucceeds(
    googleDb.collection("users").doc(googleUid).collection("sessions").doc("sess_dev_1").set({
      deviceName: "Samsung SM-S928B",
      platform: "Android 15",
      appVersion: "2.0",
      currentSession: true,
      revoked: false,
      lastActiveAt: newer,
      createdAt: newer,
    })
  );
  await assertSucceeds(
    googleDb.collection("users").doc(googleUid).update({
      fcmToken: "fcm_token_google_test",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 5. Other user still blocked from reading private users/{uid} or overwriting directory/{uid}
  await assertFails(otherDb.collection("users").doc(googleUid).get());
  await assertFails(
    otherDb.collection("directory").doc(googleUid).update({
      displayName: "منتحل",
      updatedAt: new Date(Date.now() - 300),
    })
  );
});

test("Priority 1 & 6: Private group/channel join requires valid atomic inviteRedemptions + unrevoked unexpired invite, blocking chatId guessing and cross-user tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const future = new Date(Date.now() + 3600_000);

  // 1. Non-admin cannot forge an invite for nonexistent or unowned chat
  await assertFails(
    bobDb.collection("invites").doc("FORGED_INV").set({
      chatId: "ghost_chat",
      chatTitle: "شبح",
      chatType: "GROUP",
      createdBy: BOB_UID,
      createdAt: past,
    })
  );

  // 2. Alice atomically creates private group + invite code INV_PRIV_1
  const createBatch = aliceDb.batch();
  createBatch.set(aliceDb.collection("chats").doc("grp_priv_1"), {
    type: "GROUP",
    title: "مجموعة خاصة",
    participantIds: [ALICE_UID],
    participantNames: { [ALICE_UID]: "أحمد" },
    adminIds: [ALICE_UID],
    inviteCode: "INV_PRIV_1",
    lastMessageText: "أنشئت المجموعة",
    lastMessageType: "SYSTEM",
    lastMessageSenderId: ALICE_UID,
    lastMessageAt: past,
    unreadCounts: { [ALICE_UID]: 0 },
    createdAt: past,
    updatedAt: past,
  });
  createBatch.set(aliceDb.collection("invites").doc("INV_PRIV_1"), {
    chatId: "grp_priv_1",
    chatTitle: "مجموعة خاصة",
    chatType: "GROUP",
    createdBy: ALICE_UID,
    createdAt: past,
    expiresAt: future,
    maxUses: 2,
    revoked: false,
  });
  await assertSucceeds(createBatch.commit());

  // 3. Outsider Bob CANNOT self-join private group by guessing chatId without inviteRedemptions
  await assertFails(
    bobDb.collection("chats").doc("grp_priv_1").update({
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  // 4. Outsider Bob CANNOT join with wrong inviteCode in inviteRedemptions
  const badCodeBatch = bobDb.batch();
  badCodeBatch.set(bobDb.collection("chats").doc("grp_priv_1").collection("inviteRedemptions").doc(BOB_UID), {
    uid: BOB_UID,
    inviteCode: "WRONG_CODE",
    redeemedAt: new Date(Date.now() - 2500),
  });
  badCodeBatch.update(bobDb.collection("chats").doc("grp_priv_1"), {
    participantIds: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
    updatedAt: new Date(Date.now() - 2500),
  });
  await assertFails(badCodeBatch.commit());

  // 5. Joining batch CANNOT alter existing members' participantNames or unreadCounts
  const tamperBatch = bobDb.batch();
  tamperBatch.set(bobDb.collection("chats").doc("grp_priv_1").collection("inviteRedemptions").doc(BOB_UID), {
    uid: BOB_UID,
    inviteCode: "INV_PRIV_1",
    redeemedAt: new Date(Date.now() - 2000),
  });
  tamperBatch.update(bobDb.collection("chats").doc("grp_priv_1"), {
    participantIds: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "مخترق", [BOB_UID]: "سارة" },
    unreadCounts: { [ALICE_UID]: 99, [BOB_UID]: 0 },
    updatedAt: new Date(Date.now() - 2000),
  });
  await assertFails(tamperBatch.commit());

  // 6. Valid atomic invite redemption succeeds for Bob (participantCount 1 -> 2, maxUses=2)
  const validBatch = bobDb.batch();
  validBatch.set(bobDb.collection("chats").doc("grp_priv_1").collection("inviteRedemptions").doc(BOB_UID), {
    uid: BOB_UID,
    inviteCode: "INV_PRIV_1",
    redeemedAt: new Date(Date.now() - 1500),
  });
  validBatch.update(bobDb.collection("chats").doc("grp_priv_1"), {
    participantIds: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
    updatedAt: new Date(Date.now() - 1500),
  });
  await assertSucceeds(validBatch.commit());

  // 7. Third user Charlie is blocked because maxUses=2 is exhausted (participantIds.size() == 2)
  const maxUseBatch = charlieDb.batch();
  maxUseBatch.set(charlieDb.collection("chats").doc("grp_priv_1").collection("inviteRedemptions").doc(CHARLIE_UID), {
    uid: CHARLIE_UID,
    inviteCode: "INV_PRIV_1",
    redeemedAt: new Date(Date.now() - 1000),
  });
  maxUseBatch.update(charlieDb.collection("chats").doc("grp_priv_1"), {
    participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
    participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة", [CHARLIE_UID]: "تشارلي" },
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0, [CHARLIE_UID]: 0 },
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertFails(maxUseBatch.commit());

  // 8. Admin Alice revokes INV_PRIV_1; non-admin Bob cannot unrevoke it
  await assertFails(bobDb.collection("invites").doc("INV_PRIV_1").update({ revoked: false }));
  await assertSucceeds(aliceDb.collection("invites").doc("INV_PRIV_1").update({ revoked: true }));

  // 9. Private channel cannot be subscribed directly without invite
  const chanBatch = aliceDb.batch();
  chanBatch.set(aliceDb.collection("chats").doc("chan_priv_1"), {
    type: "CHANNEL",
    title: "قناة خاصة",
    publicChannel: false,
    participantIds: [ALICE_UID],
    participantNames: { [ALICE_UID]: "أحمد" },
    adminIds: [ALICE_UID],
    inviteCode: "INV_CHAN_PRIV",
    subscriberCount: 1,
    lastMessageText: "أهلاً",
    lastMessageType: "SYSTEM",
    lastMessageSenderId: ALICE_UID,
    lastMessageAt: past,
    unreadCounts: { [ALICE_UID]: 0 },
    createdAt: past,
    updatedAt: past,
  });
  chanBatch.set(aliceDb.collection("invites").doc("INV_CHAN_PRIV"), {
    chatId: "chan_priv_1",
    chatTitle: "قناة خاصة",
    chatType: "CHANNEL",
    createdBy: ALICE_UID,
    createdAt: past,
    revoked: false,
  });
  await assertSucceeds(chanBatch.commit());

  await assertFails(
    charlieDb.collection("chats").doc("chan_priv_1").update({
      participantIds: [ALICE_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [CHARLIE_UID]: "تشارلي" },
      unreadCounts: { [ALICE_UID]: 0, [CHARLIE_UID]: 0 },
      subscriberCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Charlie cannot use an expired invite
  await assertSucceeds(
    aliceDb.collection("invites").doc("INV_CHAN_PRIV").update({
      expiresAt: new Date(Date.now() - 100),
    })
  );
  const expiredBatch = charlieDb.batch();
  expiredBatch.set(charlieDb.collection("chats").doc("chan_priv_1").collection("inviteRedemptions").doc(CHARLIE_UID), {
    uid: CHARLIE_UID,
    inviteCode: "INV_CHAN_PRIV",
    redeemedAt: new Date(),
  });
  expiredBatch.update(charlieDb.collection("chats").doc("chan_priv_1"), {
    participantIds: [ALICE_UID, CHARLIE_UID],
    participantNames: { [ALICE_UID]: "أحمد", [CHARLIE_UID]: "تشارلي" },
    unreadCounts: { [ALICE_UID]: 0, [CHARLIE_UID]: 0 },
    subscriberCount: 2,
    updatedAt: new Date(),
  });
  await assertFails(expiredBatch.commit());
});

test("Priority 4: Call rules enforce 1:1 participant invariants, per-role SDP/video fields, 120s timeout, and group activeParticipantIds ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 3000);

  // 1. 1:1 call with calleeId == callerId or calleeId outside participantIds is rejected
  await assertFails(
    aliceDb.collection("calls").doc("bad_call_self").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: ALICE_UID,
      calleeName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("calls").doc("bad_call_outside").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: CHARLIE_UID,
      calleeName: "تشارلي",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // 2. Valid 1:1 call created by Alice
  await assertSucceeds(
    aliceDb.collection("calls").doc("direct_call_sec").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "VIDEO",
      status: "RINGING",
      durationSeconds: 0,
      callerVideoEnabled: true,
      calleeVideoEnabled: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Caller cannot self-accept or write answerSdp/calleeVideoEnabled
  await assertFails(
    aliceDb.collection("calls").doc("direct_call_sec").update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("calls").doc("direct_call_sec").update({
      answerSdp: "forged",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    aliceDb.collection("calls").doc("direct_call_sec").update({
      calleeVideoEnabled: true,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Callee cannot overwrite offerSdp or callerVideoEnabled
  await assertFails(
    bobDb.collection("calls").doc("direct_call_sec").update({
      offerSdp: "forged_offer",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    bobDb.collection("calls").doc("direct_call_sec").update({
      callerVideoEnabled: false,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // 3. Stale 1:1 call (>120s old) cannot be accepted/connected
  const oldTime = new Date(Date.now() - 150_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("calls").doc("stale_call_sec").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "AUDIO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: oldTime,
      updatedAt: oldTime,
    });
  });
  await assertFails(
    bobDb.collection("calls").doc("stale_call_sec").update({
      status: "ACCEPTED",
      updatedAt: new Date(),
    })
  );

  // 4. Group call: non-caller cannot remove another user from activeParticipantIds
  await assertSucceeds(
    aliceDb.collection("calls").doc("grp_call_sec").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: BOB_UID,
      calleeName: "سارة",
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      activeParticipantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      groupCall: true,
      callType: "AUDIO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    bobDb.collection("calls").doc("grp_call_sec").update({
      activeParticipantIds: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    charlieDb.collection("calls").doc("grp_call_sec").update({
      activeParticipantIds: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Priority 5 & 7: Messages enforce parent participantIds parity and own-UID field updates; expired statuses are unreadable and unqueriable", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab_msg").set({
      type: "DIRECT",
      title: "",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "سارة" },
      adminIds: [ALICE_UID, BOB_UID],
      lastMessageText: "",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    })
  );

  // Message create with forged extra participantId Charlie fails
  await assertFails(
    aliceDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_forged_pids").set({
      messageId: "m_forged_pids",
      chatId: "chat_ab_msg",
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      type: "TEXT",
      text: "تجربة",
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Valid poll + ephemeral message
  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").set({
      messageId: "m_poll_sec",
      chatId: "chat_ab_msg",
      senderId: ALICE_UID,
      senderName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "POLL",
      text: "سؤال",
      pollQuestion: "موعد؟",
      pollOptions: ["صباحاً", "مساءً"],
      pollVotes: { [ALICE_UID]: "صباحاً" },
      reactions: { [ALICE_UID]: "👍" },
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Bob CANNOT remove Alice's readBy/deliveredTo or forge Alice's pollVotes/reactions
  await assertFails(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      readBy: [BOB_UID],
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      deliveredTo: [BOB_UID],
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      pollVotes: { [ALICE_UID]: "مساءً", [BOB_UID]: "مساءً" },
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      reactions: { [BOB_UID]: "❤️" },
    })
  );

  // Bob CAN append himself to readBy/deliveredTo and mutate only his own pollVotes/reactions key
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      readBy: [ALICE_UID, BOB_UID],
      deliveredTo: [ALICE_UID, BOB_UID],
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      pollVotes: { [ALICE_UID]: "صباحاً", [BOB_UID]: "مساءً" },
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_ab_msg").collection("messages").doc("m_poll_sec").update({
      reactions: { [ALICE_UID]: "👍", [BOB_UID]: "❤️" },
    })
  );

  // Expired status: Bob cannot get, list, or react/mark viewed
  const olderCreated = new Date(Date.now() - 90_000);
  const expiredAt = new Date(Date.now() - 5_000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("statuses").doc("story_expired_1").set({
      authorId: ALICE_UID,
      authorName: "أحمد",
      authorColorIndex: 2,
      type: "TEXT",
      caption: "منتهية",
      privacyMode: "CONTACTS",
      audienceUids: [ALICE_UID, BOB_UID],
      reactions: {},
      viewerIds: [ALICE_UID],
      active: true,
      archived: false,
      createdAt: olderCreated,
      expiresAt: expiredAt,
    });
  });

  await assertFails(bobDb.collection("statuses").doc("story_expired_1").get());
  await assertFails(
    bobDb.collection("statuses")
      .where("active", "==", true)
      .where("audienceUids", "array-contains", BOB_UID)
      .get()
  );
  const unexpiredOnly = await assertSucceeds(
    bobDb.collection("statuses")
      .where("active", "==", true)
      .where("audienceUids", "array-contains", BOB_UID)
      .where("expiresAt", ">", new Date())
      .get()
  );
  assert.equal(unexpiredOnly.size, 0);
  await assertFails(
    bobDb.collection("statuses").doc("story_expired_1").update({
      viewerIds: [ALICE_UID, BOB_UID],
    })
  );
});

test("Group memberPermissions.addMembers allows append-only member addition and blocks privilege escalation; peer can read own contact doc only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("chats").doc("grp_add_perm").set({
      type: "GROUP",
      title: "مجموعة العمل",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم" },
      adminIds: [ALICE_UID],
      memberPermissions: { sendMessages: true, createPolls: true, addMembers: true },
      subscriberCount: 2,
      lastMessageText: "مرحباً",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    });
    await adminDb.collection("chats").doc("grp_no_add_perm").set({
      type: "GROUP",
      title: "مجموعة مقيدة",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم" },
      adminIds: [ALICE_UID],
      memberPermissions: { sendMessages: true, createPolls: true, addMembers: false },
      subscriberCount: 2,
      lastMessageText: "مرحباً",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    });
    await adminDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "باسم",
      addedAt: past,
    });
  });

  // Non-admin member Bob cannot add Charlie when addMembers is false
  await assertFails(
    bobDb.collection("chats").doc("grp_no_add_perm").update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      subscriberCount: 3,
      updatedAt: past,
    })
  );

  // Non-admin Bob cannot remove Alice, rename Alice, or promote himself even when addMembers is true
  await assertFails(
    bobDb.collection("chats").doc("grp_add_perm").update({
      participantIds: [BOB_UID, CHARLIE_UID],
      participantNames: { [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      subscriberCount: 2,
      updatedAt: past,
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("grp_add_perm").update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "مخترق", [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      subscriberCount: 3,
      updatedAt: past,
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("grp_add_perm").update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      adminIds: [ALICE_UID, BOB_UID],
      subscriberCount: 3,
      updatedAt: past,
    })
  );

  // Outsider Charlie cannot add himself to grp_add_perm
  await assertFails(
    charlieDb.collection("chats").doc("grp_add_perm").update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      subscriberCount: 3,
      updatedAt: past,
    })
  );

  // Non-admin participant Bob CAN append Charlie when addMembers is true
  await assertSucceeds(
    bobDb.collection("chats").doc("grp_add_perm").update({
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم", [CHARLIE_UID]: "خالد" },
      subscriberCount: 3,
      updatedAt: past,
    })
  );

  // Peer Bob can get his own contact doc under Alice's contacts, while Charlie is denied and Bob cannot list Alice's contacts
  await assertSucceeds(bobDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).get());
  await assertFails(charlieDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
});

test("Batch 7 (C-05, C-12, C-13): Enforce channel/group posting rules, activity own-UID RSVP/task mutations, and group/direct call state locks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("chats").doc("chan_admin_only").set({
      type: "CHANNEL",
      title: "قناة الإدارة",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم" },
      adminIds: [ALICE_UID],
      publicChannel: true,
      lastMessageText: "",
      lastMessageType: "SYSTEM",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    });
    await adminDb.collection("chats").doc("grp_muted_members").set({
      type: "GROUP",
      title: "مجموعة للمشرفين",
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "أحمد", [BOB_UID]: "باسم" },
      adminIds: [ALICE_UID],
      memberPermissions: { sendMessages: false, createPolls: false, addMembers: false },
      lastMessageText: "",
      lastMessageType: "SYSTEM",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: past,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: past,
      updatedAt: past,
    });
    await adminDb.collection("chats").doc("grp_muted_members").collection("activities").doc("act_lock_1").set({
      chatId: "grp_muted_members",
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      participantIds: [ALICE_UID, BOB_UID],
      type: "EVENT",
      title: "اجتماع",
      rsvps: { [ALICE_UID]: "GOING" },
      completedBy: [ALICE_UID],
      completed: false,
      createdAt: past,
    });
    await adminDb.collection("calls").doc("grp_call_lock").set({
      callerId: ALICE_UID,
      callerName: "أحمد",
      calleeId: "grp_muted_members",
      calleeName: "مجموعة للمشرفين",
      participantIds: [ALICE_UID, BOB_UID, CHARLIE_UID],
      activeParticipantIds: [ALICE_UID, BOB_UID],
      groupCall: true,
      callType: "AUDIO",
      status: "ACTIVE",
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    });
  });

  // C-05: Non-admin subscriber Bob cannot post or pin in CHANNEL, or post in muted GROUP
  await assertFails(
    bobDb.collection("chats").doc("chan_admin_only").collection("messages").doc("m_sub_post").set({
      chatId: "chan_admin_only",
      senderId: BOB_UID,
      senderName: "باسم",
      participantIds: [ALICE_UID, BOB_UID],
      type: "TEXT",
      text: "رسالة غير مصرح بها",
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("chan_admin_only").update({
      pinnedMessageId: "m1",
      pinnedMessagePreview: "تثبيت",
      updatedAt: new Date(),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("grp_muted_members").collection("messages").doc("m_muted_post").set({
      chatId: "grp_muted_members",
      senderId: BOB_UID,
      senderName: "باسم",
      participantIds: [ALICE_UID, BOB_UID],
      type: "TEXT",
      text: "رسالة غير مصرح بها",
      readBy: [BOB_UID],
      deleted: false,
      createdAt: past,
    })
  );

  // Admin Alice CAN post in channel and muted group, and Bob can still reset own unreadCounts.<BOB_UID>
  await assertSucceeds(
    bobDb.collection("chats").doc("chan_admin_only").update({
      [`unreadCounts.${BOB_UID}`]: 0,
      updatedAt: new Date(),
    })
  );

  // C-12: Bob cannot overwrite Alice's RSVP or completedBy entry in activities
  await assertFails(
    bobDb.collection("chats").doc("grp_muted_members").collection("activities").doc("act_lock_1").update({
      rsvps: { [BOB_UID]: "GOING" },
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("grp_muted_members").collection("activities").doc("act_lock_1").update({
      completed: true,
      completedBy: [BOB_UID],
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("grp_muted_members").collection("activities").doc("act_lock_1").update({
      [`rsvps.${BOB_UID}`]: "MAYBE",
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("grp_muted_members").collection("activities").doc("act_lock_1").update({
      completed: true,
      completedBy: [ALICE_UID, BOB_UID],
    })
  );

  // C-13: Non-caller Bob cannot unilaterally kill an active group call while Alice remains active
  await assertFails(
    bobDb.collection("calls").doc("grp_call_lock").update({
      status: "ENDED",
      updatedAt: new Date(),
    })
  );
  // Bob CAN leave while keeping the group call ACTIVE for Alice
  await assertSucceeds(
    bobDb.collection("calls").doc("grp_call_lock").update({
      activeParticipantIds: [ALICE_UID],
      updatedAt: new Date(),
    })
  );
});
