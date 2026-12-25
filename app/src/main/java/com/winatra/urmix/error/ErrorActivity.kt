/*
 * SPDX-FileCopyrightText: 2015-2026 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.winatra.urmix.error

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.grack.nanojson.JsonWriter
import com.winatra.urmix.BuildConfig
import com.winatra.urmix.R
import com.winatra.urmix.databinding.ActivityErrorBinding
import com.winatra.urmix.util.Localization
import com.winatra.urmix.util.ThemeHelper
import com.winatra.urmix.util.external_communication.ShareUtils
import com.winatra.urmix.util.text.setTextWithLinks
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * This activity is used to show error details and allow reporting them in various ways.
 * Use [ErrorUtil.openActivity] to correctly open this activity.
 */
class ErrorActivity : AppCompatActivity() {
    private lateinit var errorInfo: ErrorInfo
    private lateinit var currentTimeStamp: String

    private lateinit var binding: ActivityErrorBinding

    private val contentCountryString: String
        get() = Localization.getPreferredContentCountry(this).countryCode

    private val contentLanguageString: String
        get() = Localization.getPreferredLocalization(this).localizationCode

    private val appLanguage: String
        get() = Localization.getAppLocale().toString()

    private val osString: String
        get() {
            val name = System.getProperty("os.name")!!
            val osBase = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Build.VERSION.BASE_OS.ifEmpty { "Android" }
            } else {
                "Android"
            }
            return "$name $osBase ${Build.VERSION.RELEASE} - ${Build.VERSION.SDK_INT}"
        }

    private val errorEmailSubject: String
        get() = "$ERROR_EMAIL_SUBJECT ${getString(R.string.app_name)} ${BuildConfig.VERSION_NAME}"

    // /////////////////////////////////////////////////////////////////////
    // Activity lifecycle
    // /////////////////////////////////////////////////////////////////////

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeHelper.setDayNightMode(this)
        ThemeHelper.setTheme(this)

        binding = ActivityErrorBinding.inflate(layoutInflater)
        setContentView(binding.getRoot())

        setSupportActionBar(binding.toolbarLayout.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setTitle(R.string.error_report_title)
            setDisplayShowTitleEnabled(true)
        }

        errorInfo = IntentCompat.getParcelableExtra(intent, ERROR_INFO, ErrorInfo::class.java)!!

        // print current time, as zoned ISO8601 timestamp
        currentTimeStamp = ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        binding.errorTechnicalDetailsToggle.setOnClickListener {
            val showingDetails = binding.errorTechnicalDetails.visibility == View.VISIBLE
            binding.errorTechnicalDetails.visibility = if (showingDetails) {
                View.GONE
            } else {
                View.VISIBLE
            }
            binding.errorTechnicalDetailsTitle.setText(
                if (showingDetails) {
                    R.string.error_show_technical_details
                } else {
                    R.string.error_hide_technical_details
                }
            )
            binding.errorTechnicalDetailsChevron.setImageResource(
                if (showingDetails) {
                    R.drawable.ic_arrow_drop_down
                } else {
                    R.drawable.ic_arrow_drop_up
                }
            )
        }

        val browserUrl = errorInfo.openInBrowserUrl
        if (!browserUrl.isNullOrBlank()) {
            binding.errorOpenInBrowserButton.visibility = View.VISIBLE
            binding.errorOpenInBrowserButton.setOnClickListener {
                ShareUtils.openUrlInApp(this, browserUrl)
            }
        }

        binding.errorReportEmailButton.setOnClickListener { _ ->
            openPrivacyPolicyDialog(this, "EMAIL")
        }

        binding.errorReportCopyButton.setOnClickListener { _ ->
            ShareUtils.copyToClipboard(this, buildMarkdown())
            Toast.makeText(this, R.string.error_copied_toast, Toast.LENGTH_SHORT).show()
        }

        binding.errorReportGitHubButton.setOnClickListener { _ ->
            openPrivacyPolicyDialog(this, "GITHUB")
        }

        // normal bugreport
        buildInfo(errorInfo)
        binding.errorMessageView.setTextWithLinks(errorInfo.getMessage(this))
        binding.errorView.text = formErrorText(errorInfo.stackTraces)

        // print stack trace once again for debugging:
        errorInfo.stackTraces.forEach { Log.e(TAG, it) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.error_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                onBackPressed()
                true
            }

            R.id.menu_item_share_error -> {
                ShareUtils.shareText(
                    applicationContext,
                    getString(R.string.error_report_title),
                    buildJson()
                )
                true
            }

            else -> false
        }
    }

    private fun openPrivacyPolicyDialog(context: Context, action: String) {
        AlertDialog.Builder(context)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .setTitle(R.string.privacy_policy_title)
            .setMessage(R.string.start_accept_privacy_policy)
            .setCancelable(false)
            .setNeutralButton(R.string.read_privacy_policy) { _, _ ->
                ShareUtils.openUrlInApp(context, context.getString(R.string.privacy_policy_url))
            }
            .setPositiveButton(R.string.accept) { _, _ ->
                if (action == "EMAIL") { // send on email
                    val intent = Intent(Intent.ACTION_SENDTO)
                        .setData("mailto:".toUri()) // only email apps should handle this
                        .putExtra(Intent.EXTRA_EMAIL, arrayOf(ERROR_EMAIL_ADDRESS))
                        .putExtra(Intent.EXTRA_SUBJECT, errorEmailSubject)
                        .putExtra(Intent.EXTRA_TEXT, buildJson())
                    ShareUtils.openIntentInApp(context, intent)
                } else if (action == "GITHUB") { // open the NewPipe issue page on GitHub
                    ShareUtils.openUrlInApp(this, ERROR_GITHUB_ISSUE_URL)
                }
            }
            .setNegativeButton(R.string.decline, null)
            .show()
    }

    private fun formErrorText(stacktrace: Array<String>): String {
        val separator = "-------------------------------------"
        return stacktrace.joinToString(separator + "\n", separator + "\n", separator)
    }

    private fun buildInfo(info: ErrorInfo) {
        binding.errorInfoLabelsView.text = getString(R.string.info_labels)

        val text = info.userAction.message + "\n" +
            info.request + "\n" +
            contentLanguageString + "\n" +
            contentCountryString + "\n" +
            appLanguage + "\n" +
            info.getServiceName() + "\n" +
            currentTimeStamp + "\n" +
            packageName + "\n" +
            BuildConfig.VERSION_NAME + "\n" +
            osString

        binding.errorInfosView.text = text
    }

    private fun buildJson(): String {
        try {
            return JsonWriter.string()
                .`object`()
                .value("user_action", errorInfo.userAction.message)
                .value("request", errorInfo.request)
                .value("content_language", contentLanguageString)
                .value("content_country", contentCountryString)
                .value("app_language", appLanguage)
                .value("service", errorInfo.getServiceName())
                .value("package", packageName)
                .value("version", BuildConfig.VERSION_NAME)
                .value("os", osString)
                .value("time", currentTimeStamp)
                .array("exceptions", errorInfo.stackTraces.toList())
                .value("user_comment", binding.errorCommentBox.getText().toString())
                .end()
                .done()
        } catch (exception: Exception) {
            Log.e(TAG, "Error while erroring: Could not build json", exception)
        }

        return ""
    }

    private fun buildMarkdown(): String {
        try {
            return buildString(1024) {
                val userComment = binding.errorCommentBox.text.toString()
                if (userComment.isNotEmpty()) {
                    appendLine(userComment)
                }

                // basic error info
                appendLine("## Exception")
                appendLine("* __User Action:__ ${errorInfo.userAction.message}")
                appendLine("* __Request:__ ${errorInfo.request}")
                appendLine("* __Content Country:__ $contentCountryString")
                appendLine("* __Content Language:__ $contentLanguageString")
                appendLine("* __App Language:__ $appLanguage")
                appendLine("* __Service:__ ${errorInfo.getServiceName()}")
                appendLine("* __Timestamp:__ $currentTimeStamp")
                appendLine("* __Package:__ $packageName")
                appendLine("* __Service:__ ${errorInfo.getServiceName()}")
                appendLine("* __Version:__ ${BuildConfig.VERSION_NAME}")
                appendLine("* __OS:__ $osString")

                // Collapse all logs to a single paragraph when there are more than one
                // to keep the GitHub issue clean.
                if (errorInfo.stackTraces.size > 1) {
                    append("<details><summary><b>Exceptions (")
                    append(errorInfo.stackTraces.size)
                    append(")</b></summary><p>\n")
                }

                // add the logs
                errorInfo.stackTraces.forEachIndexed { index, stacktrace ->
                    append("<details><summary><b>Crash log ")
                    if (errorInfo.stackTraces.size > 1) {
                        append(index + 1)
                    }
                    append("</b>")
                    append("</summary><p>\n")
                    append("\n```\n${stacktrace}\n```\n")
                    append("</details>\n")
                }

                // make sure to close everything
                if (errorInfo.stackTraces.size > 1) {
                    append("</p></details>\n")
                }

                append("<hr>\n")
            }
        } catch (exception: Exception) {
            Log.e(TAG, "Error while erroring: Could not build markdown", exception)
            return ""
        }
    }

    companion object {
        // LOG TAGS
        private val TAG = ErrorActivity::class.java.toString()

        // BUNDLE TAGS
        const val ERROR_INFO = "error_info"

        private const val ERROR_EMAIL_ADDRESS = "winatraofficial2407@gmail.com"
        private const val ERROR_EMAIL_SUBJECT = "Exception in "

        private const val ERROR_GITHUB_ISSUE_URL = "https://github.com/Winatra/URMIX/issues"
    }
}
