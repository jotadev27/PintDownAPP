package com.jotadev.pintdown.data.history

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

sealed interface DeleteResult {
    data object Done : DeleteResult
    /** The system must ask the user (file created before a reinstall): launch, then call [HistoryRepository.forget]. */
    data class NeedsConsent(val request: IntentSender) : DeleteResult
}

@Singleton
class HistoryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: HistoryDao,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    val entries: Flow<List<HistoryEntry>> = dao.observeAll()

    fun forPin(pinId: String): Flow<List<HistoryEntry>> = dao.observeForPin(pinId)

    suspend fun add(entry: HistoryEntry) = withContext(Dispatchers.IO) { dao.insert(entry) }

    suspend fun forget(ids: List<Long>) = withContext(Dispatchers.IO) { dao.delete(ids) }

    suspend fun clear() = withContext(Dispatchers.IO) { dao.clear() }

    /**
     * True when the app still owns the file and can delete it on its own. When it can't (the file
     * was saved before a reinstall), Android shows its own confirmation, so the app must not ask too.
     */
    suspend fun owns(entry: HistoryEntry): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.query(entry.uri.toUri(), arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME), null, null, null)
                ?.use { it.moveToFirst() && it.getString(0) == context.packageName } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /**
     * After the user allowed the system request: Android 11+ already deleted the file, Android 10
     * only granted access, so delete it now. Then drop the row.
     */
    suspend fun finishDelete(entry: HistoryEntry) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            runCatching { resolver.delete(entry.uri.toUri(), null, null) }
        }
        dao.delete(listOf(entry.id))
    }

    /** Deletes the files and their rows. */
    suspend fun deleteFiles(entries: List<HistoryEntry>): DeleteResult = withContext(Dispatchers.IO) {
        val blocked = ArrayList<Uri>()
        val done = ArrayList<Long>()
        for (entry in entries) {
            val uri = entry.uri.toUri()
            try {
                resolver.delete(uri, null, null)
                done += entry.id
            } catch (e: SecurityException) {
                blocked += uri
            }
        }
        dao.delete(done)
        when {
            blocked.isEmpty() -> DeleteResult.Done
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                DeleteResult.NeedsConsent(MediaStore.createDeleteRequest(resolver, blocked).intentSender)
            else -> {
                // Android 10: one file at a time through RecoverableSecurityException.
                val uri = blocked.first()
                val request = try {
                    resolver.delete(uri, null, null); null
                } catch (e: RecoverableSecurityException) {
                    e.userAction.actionIntent.intentSender
                }
                request?.let { DeleteResult.NeedsConsent(it) } ?: DeleteResult.Done
            }
        }
    }

    /** Drops rows whose file was deleted outside the app (gallery, file manager). */
    suspend fun pruneMissing() = withContext(Dispatchers.IO) {
        val missing = dao.allUris().filter { !exists(it.uri.toUri()) }.map { it.id }
        if (missing.isNotEmpty()) dao.delete(missing)
    }

    private fun exists(uri: Uri): Boolean = try {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count > 0 } ?: false
    } catch (_: SecurityException) {
        true // can't tell (ownership lost): keep it
    } catch (_: IllegalArgumentException) {
        false
    }
}
