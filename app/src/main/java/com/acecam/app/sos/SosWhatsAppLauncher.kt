package com.acecam.app.sos

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.acecam.app.BuildConfig
import java.io.File

/**
 * Builds & launches WhatsApp / WhatsApp Business intents directly to the configured emergency
 * contact.
 * - SOS dispatch ALWAYS uses lightweight text + Google Maps link only (`buildTextIntent`).
 * - Library manual share can share a completed recording (`launchVideoWithCaption`).
 * Requires zero INTERNET permission inside AceCam.
 */
object SosWhatsAppLauncher {

    fun resolveInstalledPackage(context: Context, preferred: WhatsAppVariant): String? {
        val ordered = if (preferred == WhatsAppVariant.BUSINESS) {
            listOf(WhatsAppVariant.BUSINESS.packageName, WhatsAppVariant.STANDARD.packageName)
        } else {
            listOf(WhatsAppVariant.STANDARD.packageName, WhatsAppVariant.BUSINESS.packageName)
        }
        return ordered.firstOrNull { isPackageInstalled(context, it) }
    }

    fun buildTextIntent(
        context: Context,
        rawPhone: String,
        message: String,
        preferredVariant: WhatsAppVariant
    ): Intent {
        val digits = SosPhoneFormatter.toWhatsAppDigits(rawPhone)
        val pkg = resolveInstalledPackage(context, preferredVariant)

        if (digits.isNotEmpty() && pkg != null) {
            val waUri = Uri.parse("https://wa.me/$digits?text=${Uri.encode(message)}")
            return Intent(Intent.ACTION_VIEW, waUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            if (digits.isNotEmpty()) {
                putExtra("jid", "$digits@s.whatsapp.net")
            }
            if (pkg != null) {
                setPackage(pkg)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (pkg != null) {
            sendIntent
        } else {
            Intent.createChooser(sendIntent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildVideoWithCaptionIntent(
        context: Context,
        rawPhone: String,
        videoFile: File,
        caption: String,
        preferredVariant: WhatsAppVariant
    ): Intent {
        if (!videoFile.exists() || videoFile.length() <= 0L) {
            return buildTextIntent(context, rawPhone, caption, preferredVariant)
        }

        val digits = SosPhoneFormatter.toWhatsAppDigits(rawPhone)
        val pkg = resolveInstalledPackage(context, preferredVariant)

        val contentUri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                videoFile
            )
        }.getOrNull() ?: return buildTextIntent(context, rawPhone, caption, preferredVariant)

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            if (caption.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, caption)
            }
            if (digits.isNotEmpty()) {
                putExtra("jid", "$digits@s.whatsapp.net")
            }
            if (pkg != null) {
                setPackage(pkg)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return if (pkg != null) {
            shareIntent
        } else {
            Intent.createChooser(shareIntent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchVideoWithCaption(
        context: Context,
        rawPhone: String,
        videoFile: File,
        caption: String,
        preferredVariant: WhatsAppVariant
    ): Boolean {
        val intent = buildVideoWithCaptionIntent(context, rawPhone, videoFile, caption, preferredVariant)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }
}
