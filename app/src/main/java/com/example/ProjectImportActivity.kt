package com.example

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.zenith.studio.domain.serialization.ProjectArchiveManager

/**
 * Inbound Intent Router for `.dproj` and `.zenith` Project Archives.
 *
 * Configured with a 3-Tier `<intent-filter>` in `AndroidManifest.xml` to handle:
 * 1. Wildcard MIME with multi-dot `pathPattern` + API 31+ `pathAdvancedPattern`
 * 2. Null-MIME filter (no `<data android:mimeType>` tag) for Samsung My Files & legacy explorers
 * 3. Pathless `scheme="content"` + `mimeType="application/octet-stream"` for Gmail / Google Files / WhatsApp
 *    opaque `content://` URIs where the filename is hidden in `OpenableColumns.DISPLAY_NAME`.
 */
class ProjectImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        @Suppress("DEPRECATION")
        val inboundUri = intent?.data
            ?: intent?.getParcelableExtra(Intent.EXTRA_STREAM)
            ?: intent?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0)?.uri else null }

        if (inboundUri == null) {
            finish()
            return
        }

        val metadata = ProjectArchiveManager.inspectInboundUri(this, inboundUri)

        val launchMain = Intent(this, MainActivity::class.java).apply {
            action = ACTION_IMPORT_PROJECT_ARCHIVE
            data = inboundUri
            clipData = ClipData.newRawUri(metadata.displayName, inboundUri)
            putExtra(EXTRA_IMPORT_DISPLAY_NAME, metadata.displayName)
            putExtra(EXTRA_IMPORT_IS_ZIP, metadata.isZipContainer)
            addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        startActivity(launchMain)
        finish()
    }

    companion object {
        const val ACTION_IMPORT_PROJECT_ARCHIVE = "com.example.action.IMPORT_PROJECT_ARCHIVE"
        const val EXTRA_IMPORT_DISPLAY_NAME = "extra_import_display_name"
        const val EXTRA_IMPORT_IS_ZIP = "extra_import_is_zip"
    }
}
