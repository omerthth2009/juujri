package com.example.data.repository.auth

import com.example.data.firestore.BoundedLruCache
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.isPermissionDeniedFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.model.CallRecord
import com.example.data.model.ContactRecord
import com.example.data.model.ContactRequest
import com.example.data.model.ContactRequestStatus
import com.example.data.model.DirectoryUser
import com.example.data.model.PrivateUser
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

internal class AuthContactsDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val repoCacheScope: CoroutineScope,
    private val requireUserId: () -> String,
    private val ensureCacheScopeForUid: (String) -> Unit,
    private val updateChatPreferenceList: suspend (fieldName: String, targetId: String, currentList: List<String>) -> Result<Boolean>,
) {
    private val sharedContactsFlows = BoundedLruCache<String, SharedFlow<Result<List<ContactRecord>>>>(maxEntries = 8)
    private val sharedIncomingRequestsFlows = BoundedLruCache<String, SharedFlow<Result<List<ContactRequest>>>>(maxEntries = 8)
    private val sharedOutgoingRequestsFlows = BoundedLruCache<String, SharedFlow<Result<List<ContactRequest>>>>(maxEntries = 8)

    fun clearCaches() {
        sharedContactsFlows.clear()
        sharedIncomingRequestsFlows.clear()
        sharedOutgoingRequestsFlows.clear()
    }

    fun observeContacts(uid: String): Flow<List<ContactRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedContactsFlows.getOrPut(uid) {
            db.collection("users").document(uid).collection("contacts")
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        ContactRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.displayName.lowercase() }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.LIST, "users/$uid/contacts")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedContactsFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    fun observeIncomingContactRequests(uid: String): Flow<List<ContactRequest>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedIncomingRequestsFlows.getOrPut(uid) {
            db.collection("contact_requests")
                .whereArrayContains("participantIds", uid)
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        ContactRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { it.toUid == uid && it.resolvedStatus() == ContactRequestStatus.PENDING }
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.LIST, "contact_requests")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedIncomingRequestsFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    fun observeOutgoingContactRequests(uid: String): Flow<List<ContactRequest>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedOutgoingRequestsFlows.getOrPut(uid) {
            db.collection("contact_requests")
                .whereArrayContains("participantIds", uid)
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        ContactRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { it.fromUid == uid && it.resolvedStatus() == ContactRequestStatus.PENDING }
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.LIST, "contact_requests")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedOutgoingRequestsFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    suspend fun sendContactRequest(
        target: DirectoryUser,
        currentProfile: PrivateUser?,
    ): Result<ContactRequestStatus> {
        val myUid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        if (target.uid.isBlank() || target.uid == myUid) {
            return Result.failure(IllegalArgumentException("لا يمكنك إرسال طلب تواصل لنفسك"))
        }
        val pairId = CallRecord.pairKey(myUid, target.uid)
        return try {
            val myContactSnap = db.collection("users").document(myUid)
                .collection("contacts").document(target.uid).get().await()
            if (myContactSnap.exists()) {
                return Result.success(ContactRequestStatus.ACCEPTED)
            }

            val reqRef = db.collection("contact_requests").document(pairId)
            val existing = reqRef.get().await().toObject(ContactRequest::class.java)
            if (existing != null && existing.resolvedStatus() == ContactRequestStatus.PENDING) {
                if (existing.toUid == myUid && existing.fromUid == target.uid) {
                    acceptContactRequest(existing, currentProfile).getOrThrow()
                    return Result.success(ContactRequestStatus.ACCEPTED)
                }
                return Result.success(ContactRequestStatus.PENDING)
            }

            val myName = currentProfile?.displayName?.takeIf { it.isNotBlank() }
                ?: auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
                ?: "مستخدم وصال"
            val payload = mutableMapOf<String, Any?>(
                "fromUid" to myUid,
                "fromName" to myName.take(60),
                "fromUsername" to currentProfile?.username?.takeIf { it.isNotBlank() },
                "toUid" to target.uid,
                "toName" to target.displayName.ifBlank { "مستخدم وصال" }.take(60),
                "toUsername" to target.username?.takeIf { it.isNotBlank() },
                "participantIds" to listOf(myUid, target.uid).sorted(),
                "status" to ContactRequestStatus.PENDING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            reqRef.set(payload).await()
            Result.success(ContactRequestStatus.PENDING)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "contact_requests/$pairId")
            Result.failure(e)
        }
    }

    suspend fun acceptContactRequest(
        request: ContactRequest,
        currentProfile: PrivateUser?,
    ): Result<Unit> {
        val myUid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        if (request.toUid != myUid) {
            return Result.failure(IllegalStateException("غير مصرح بقبول هذا الطلب"))
        }
        val peerUid = request.fromUid
        val reqId = request.id.ifBlank { CallRecord.pairKey(myUid, peerUid) }
        return try {
            val myName = currentProfile?.displayName?.takeIf { it.isNotBlank() }
                ?: auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
                ?: request.toName.ifBlank { "مستخدم وصال" }
            val myUsername = currentProfile?.username?.takeIf { it.isNotBlank() } ?: request.toUsername
            val myNorm = currentProfile?.normalizedUsername?.takeIf { it.isNotBlank() } ?: myUsername?.lowercase()
            val peerName = request.fromName.ifBlank { "مستخدم وصال" }
            val peerUsername = request.fromUsername?.takeIf { it.isNotBlank() }
            val peerNorm = peerUsername?.lowercase()

            val reqRef = db.collection("contact_requests").document(reqId)
            val myContactRef = db.collection("users").document(myUid).collection("contacts").document(peerUid)
            val peerContactRef = db.collection("users").document(peerUid).collection("contacts").document(myUid)

            val myContactExists = runCatching { myContactRef.get().await().exists() }.getOrDefault(false)
            val peerContactKnownExists = runCatching { peerContactRef.get().await().exists() }.getOrNull()

            suspend fun commitAcceptBatch(includePeerContactCreate: Boolean) {
                val batch = db.batch()
                batch.update(
                    reqRef,
                    mapOf(
                        "status" to ContactRequestStatus.ACCEPTED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                if (myContactExists) {
                    batch.update(
                        myContactRef,
                        mapOf(
                            "displayName" to peerName.take(60),
                            "username" to peerUsername,
                            "normalizedUsername" to peerNorm,
                        ).filterValues { it != null }
                    )
                } else {
                    batch.set(
                        myContactRef,
                        mapOf(
                            "uid" to peerUid,
                            "displayName" to peerName.take(60),
                            "username" to peerUsername,
                            "normalizedUsername" to peerNorm,
                            "requestId" to reqId,
                            "addedAt" to FieldValue.serverTimestamp(),
                        ).filterValues { it != null }
                    )
                }
                if (includePeerContactCreate && peerContactKnownExists != true) {
                    batch.set(
                        peerContactRef,
                        mapOf(
                            "uid" to myUid,
                            "displayName" to myName.take(60),
                            "username" to myUsername,
                            "normalizedUsername" to myNorm,
                            "requestId" to reqId,
                            "addedAt" to FieldValue.serverTimestamp(),
                        ).filterValues { it != null }
                    )
                }
                batch.update(
                    db.collection("users").document(myUid),
                    mapOf(
                        "savedContactIds" to FieldValue.arrayUnion(peerUid),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.commit().await()
            }

            try {
                commitAcceptBatch(includePeerContactCreate = peerContactKnownExists != true)
            } catch (err: Exception) {
                if (peerContactKnownExists == null && isPermissionDeniedFirestoreError(err)) {
                    commitAcceptBatch(includePeerContactCreate = false)
                } else {
                    throw err
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "contact_requests/$reqId")
            Result.failure(e)
        }
    }

    suspend fun rejectContactRequest(requestId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("contact_requests").document(requestId).update(
                mapOf(
                    "status" to ContactRequestStatus.REJECTED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "contact_requests/$requestId")
            Result.failure(e)
        }
    }

    suspend fun cancelContactRequest(requestId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("contact_requests").document(requestId).update(
                mapOf(
                    "status" to ContactRequestStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "contact_requests/$requestId")
            Result.failure(e)
        }
    }

    suspend fun removeContact(peerUid: String): Result<Unit> {
        val myUid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        if (peerUid.isBlank() || peerUid == myUid) return Result.success(Unit)
        val pairId = CallRecord.pairKey(myUid, peerUid)
        return try {
            val batch = db.batch()
            batch.delete(db.collection("users").document(myUid).collection("contacts").document(peerUid))
            batch.delete(db.collection("users").document(peerUid).collection("contacts").document(myUid))
            batch.update(
                db.collection("users").document(myUid),
                mapOf(
                    "savedContactIds" to FieldValue.arrayRemove(peerUid),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            runCatching {
                val reqRef = db.collection("contact_requests").document(pairId)
                if (reqRef.get().await().exists()) {
                    reqRef.update(
                        mapOf(
                            "status" to ContactRequestStatus.CANCELLED.name,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$myUid/contacts/$peerUid")
            Result.failure(e)
        }
    }

    suspend fun toggleSavedContact(
        peerUid: String,
        currentList: List<String>,
    ): Result<Boolean> {
        val myUid = auth.currentUser?.uid
        if (peerUid.isBlank() || peerUid == myUid) return Result.success(false)
        return updateChatPreferenceList("savedContactIds", peerUid, currentList)
    }
}
