package org.fossify.gallery.extensions

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.widget.Toast
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getRealPathFromURI
import org.fossify.commons.extensions.toast
import org.fossify.gallery.R
import java.io.File
import java.io.IOException

/**
 * Protection for files that other apps ask this app to show (VIEW, REVIEW, EDIT, ATTACH_DATA).
 *
 * A file is only shown if we can prove that it lives in a folder that is also visible inside the app,
 * i.e. the folder is not excluded, not hidden (".nomedia" / dot-folder) unless hidden items are enabled,
 * or it is explicitly included. Everything we cannot verify is rejected.
 */

// Only these providers hand out URIs whose real file path we can resolve reliably.
// Any other provider could report an arbitrary path for a completely different file.
private val TRUSTED_URI_AUTHORITIES = setOf(
    "media",
    "com.android.providers.media.documents",
    "com.android.externalstorage.documents",
    "com.android.providers.downloads.documents",
    "downloads",
)

/**
 * @param uri the URI another app wants us to show
 * @param claimedRealPath optional path passed in an intent extra by the caller; it is not trusted,
 * but when present it must be allowed too because parts of the app would display it instead of [uri]
 */
fun Context.isExternalUriAllowed(uri: Uri, claimedRealPath: String? = null): Boolean {
    // URIs of our own FileProvider (not exported) are created by the app itself, e.g. for "open with" and "set as".
    if (uri.authority == "$packageName.provider") {
        return true
    }

    val resolvedPath = resolveTrustedPath(uri) ?: return false
    if (!isPathInAllowedFolder(resolvedPath)) {
        return false
    }

    return claimedRealPath.isNullOrEmpty() || isPathInAllowedFolder(claimedRealPath)
}

private fun Context.resolveTrustedPath(uri: Uri): String? {
    val path = when (uri.scheme) {
        "file" -> uri.path
        "content" -> if (uri.authority in TRUSTED_URI_AUTHORITIES) getRealPathFromURI(uri) else null
        else -> null
    }

    return path?.takeIf { it.startsWith("/") }
}

fun Context.isPathInAllowedFolder(path: String): Boolean {
    // resolve "..", symlinks and alternative spellings like /sdcard so that nobody can sneak out of an allowed folder
    val canonicalPath = try {
        File(path).canonicalPath
    } catch (e: IOException) {
        return false
    } catch (e: SecurityException) {
        return false
    }

    // includes the temporary "show hidden" state that is only reachable after the hidden-folder PIN check
    val showHidden = config.shouldShowHidden
    if (!showHidden && File(canonicalPath).name.startsWith(".")) {
        return false
    }

    return canonicalPath.getParentPath().shouldFolderBeVisible(
        excludedPaths = config.excludedFolders,
        includedPaths = config.includedFolders,
        showHidden = showHidden,
        folderNoMediaStatuses = HashMap(),
        callback = { _, _ -> }
    )
}

fun Activity.rejectExternalMedia() {
    toast(R.string.external_media_not_allowed, Toast.LENGTH_LONG)
    finish()
}
