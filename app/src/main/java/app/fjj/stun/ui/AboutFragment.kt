package app.fjj.stun.ui

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.text.InputFilter
import android.content.Context
import android.widget.EditText
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Observer
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.fjj.stun.worker.UpdateDownloadWorker
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.databinding.ActivityAboutBinding
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.ClipboardUtils
import app.fjj.stun.util.QRUtils
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AboutFragment : Fragment() {

    private companion object {
        const val DEVICE_ID_PREFERENCES = "device_identity"
        const val KEY_DEVICE_NAME = "device_name"
        const val MAX_DEVICE_NAME_LENGTH = 32
    }

    private var _binding: ActivityAboutBinding? = null
    private val binding get() = _binding!!
    private var licenseDialog: AlertDialog? = null
    private var licenseJob: Job? = null
    private var updateCheckJob: Job? = null
    private val installResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != app.fjj.stun.util.UpdateInstallStatusReceiver.ACTION_INSTALL_RESULT) return
            val status = intent.getIntExtra(app.fjj.stun.util.UpdateInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val message = if (status == PackageInstaller.STATUS_SUCCESS) {
                getString(CoreR.string.update_install_completed)
            } else {
                getString(
                    CoreR.string.update_install_failed_status_format,
                    intent.getStringExtra(app.fjj.stun.util.UpdateInstaller.EXTRA_STATUS_MESSAGE).orEmpty(),
                )
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = ActivityAboutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener {
            (requireActivity() as MainActivity).navigateToHome()
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.root.updatePadding(left = systemBars.left, right = systemBars.right)
            binding.appBar.updatePadding(top = systemBars.top)
            binding.scrollView.updatePadding(bottom = systemBars.bottom)
            binding.scrollView.clipToPadding = false
            insets
        }

        binding.btnSourceCode.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, "https://github.com/NNdroid/Stun".toUri())
            startActivity(intent)
        }

        binding.btnLicense.setOnClickListener {
            showLicenseDialog()
        }

        binding.btnFeedback.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, "https://github.com/NNdroid/Stun/issues/new".toUri())
            startActivity(intent)
        }

        binding.btnPrivacy.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, "https://nndroid.github.io/Stun/privacy_policy.html".toUri())
            startActivity(intent)
        }

        val appVersion = AppUtils.getAppVersion(requireContext())
        val libVersion = AppUtils.getLibVersion()
        binding.tvVersionInfo.text = getString(CoreR.string.about_version_format, appVersion, libVersion)
        binding.tvPackageName.text = requireContext().packageName

        binding.btnCheckUpdates.setOnClickListener { checkForUpdates(showNoUpdate = true) }
        binding.tvUpdateStatus.text = getString(CoreR.string.update_check_not_checked)
        checkForUpdates(showNoUpdate = false)
        UpdateDownloadWorker.pendingWorkId(requireContext())?.let(::observeUpdateDownload)

        val androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" }
        val apiLevel = Build.VERSION.SDK_INT
        val manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Unknown" }
        val model = Build.MODEL.orEmpty().ifBlank { "Unknown" }
        val diagnosticSummary = getString(
            CoreR.string.about_device_diagnostics_format,
            androidVersion,
            apiLevel,
            manufacturer,
            model,
            appVersion,
        )
        binding.tvDeviceDiagnostics.text = diagnosticSummary
        binding.btnCopyDeviceDiagnostics.setOnClickListener {
            ClipboardUtils.copy(
                requireContext(),
                getString(CoreR.string.about_device_diagnostics_title),
                diagnosticSummary,
                getString(CoreR.string.about_device_diagnostics_copied),
            )
        }

        // ANDROID_ID is stable across ordinary app reinstalls on Android 8+ for the
        // same app-signing key, Android user, and device. It is an identifier, not
        // an authentication credential; factory reset / signing-key changes can change it.
        val deviceId = Settings.Secure.getString(
            requireContext().contentResolver,
            Settings.Secure.ANDROID_ID,
        )
        binding.tvDeviceId.text = deviceId ?: getString(CoreR.string.value_dash)

        val devicePreferences = requireContext().getSharedPreferences(
            DEVICE_ID_PREFERENCES,
            Context.MODE_PRIVATE,
        )
        fun refreshDeviceName() {
            val savedName = devicePreferences.getString(KEY_DEVICE_NAME, null)
                ?.trim()
                ?.takeIf(String::isNotEmpty)
            binding.tvDeviceName.text = savedName ?: getString(CoreR.string.about_device_name_not_set)
        }
        refreshDeviceName()

        binding.cardDeviceName.setOnClickListener {
            val input = EditText(requireContext()).apply {
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                filters = arrayOf(InputFilter.LengthFilter(MAX_DEVICE_NAME_LENGTH))
                setText(devicePreferences.getString(KEY_DEVICE_NAME, null).orEmpty())
                hint = getString(CoreR.string.about_device_name_hint)
                setSelection(text.length)
            }
            val dialog = AlertDialog.Builder(requireContext())
                .setTitle(CoreR.string.about_device_name_dialog_title)
                .setView(input)
                .setNegativeButton(CoreR.string.cancel, null)
                .setNeutralButton(CoreR.string.about_device_name_clear, null)
                .setPositiveButton(CoreR.string.ok, null)
                .create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val name = input.text.toString().trim().replace(Regex("\\s+"), " ")
                    if (name.length > MAX_DEVICE_NAME_LENGTH) {
                        input.error = getString(CoreR.string.about_device_name_too_long, MAX_DEVICE_NAME_LENGTH)
                        return@setOnClickListener
                    }
                    if (name.isEmpty()) {
                        devicePreferences.edit().remove(KEY_DEVICE_NAME).apply()
                    } else {
                        devicePreferences.edit().putString(KEY_DEVICE_NAME, name).apply()
                    }
                    refreshDeviceName()
                    dialog.dismiss()
                    android.widget.Toast.makeText(
                        requireContext(),
                        CoreR.string.about_device_name_saved,
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    devicePreferences.edit().remove(KEY_DEVICE_NAME).apply()
                    refreshDeviceName()
                    dialog.dismiss()
                }
            }
            dialog.show()
        }
        binding.cardDeviceId.isEnabled = !deviceId.isNullOrBlank()
        binding.cardDeviceId.contentDescription = getString(CoreR.string.about_device_id_copy)
        binding.cardDeviceId.setOnClickListener {
            deviceId?.takeIf(String::isNotBlank)?.let { id ->
                ClipboardUtils.copy(
                    requireContext(),
                    getString(CoreR.string.about_device_id),
                    id,
                    getString(CoreR.string.about_device_id_copied),
                )
            }
        }

        binding.btnDeviceIdShare.setOnClickListener {
            deviceId?.takeIf(String::isNotBlank)?.let { id ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, id)
                }
                startActivity(Intent.createChooser(shareIntent, getString(CoreR.string.about_device_id_share)))
            }
        }

        binding.btnDeviceIdQr.setOnClickListener {
            deviceId?.takeIf(String::isNotBlank)?.let { id ->
                val qrBitmap = QRUtils.generateQRCode(id, 640, 640)
                if (qrBitmap == null) {
                    android.widget.Toast.makeText(
                        requireContext(),
                        CoreR.string.error_unknown,
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                    return@setOnClickListener
                }
                val qrImage = ImageView(requireContext()).apply {
                    setImageBitmap(qrBitmap)
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(24, 24, 24, 24)
                }
                AlertDialog.Builder(requireContext())
                    .setTitle(CoreR.string.about_device_id_qr_title)
                    .setView(qrImage)
                    .setPositiveButton(CoreR.string.close, null)
                    .setNeutralButton(CoreR.string.about_device_id_copy) { _, _ ->
                        ClipboardUtils.copy(
                            requireContext(),
                            getString(CoreR.string.about_device_id),
                            id,
                            getString(CoreR.string.about_device_id_copied),
                        )
                    }
                    .show()
            }
        }
    }


    private fun checkForUpdates(showNoUpdate: Boolean) {
        updateCheckJob?.cancel()
        binding.btnCheckUpdates.isEnabled = false
        binding.tvUpdateStatus.text = getString(CoreR.string.update_checking)
        val appContext = requireContext().applicationContext
        val currentVersion = AppUtils.getAppVersion(appContext)
        updateCheckJob = viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { app.fjj.stun.util.UpdateManager.check(appContext, currentVersion, forceNetwork = showNoUpdate) }
            }
            val currentBinding = _binding ?: return@launch
            currentBinding.btnCheckUpdates.isEnabled = true
            result.fold(
                onSuccess = { checked ->
                    when (checked.updateAvailable) {
                        true -> {
                            currentBinding.tvUpdateStatus.text = getString(
                                if (checked.fromCache) CoreR.string.update_cached_format else CoreR.string.update_available_format,
                                checked.release.tagName
                            )
                            val preferences = appContext.getSharedPreferences(
                                "release_update_checker", Context.MODE_PRIVATE
                            )
                            val shouldPrompt = showNoUpdate ||
                                preferences.getString("last_prompted_tag", null) != checked.release.tagName
                            if (shouldPrompt) {
                                preferences.edit().putString("last_prompted_tag", checked.release.tagName).apply()
                                androidx.appcompat.app.AlertDialog.Builder(requireContext())
                                    .setTitle(CoreR.string.update_available_title)
                                    .setMessage(buildString {
                                        append(checked.release.title)
                                        if (checked.release.notes.isNotBlank()) {
                                            append("\n\n")
                                            append(checked.release.notes.take(2500))
                                        }
                                    })
                                    .setNegativeButton(CoreR.string.close, null)
                                    .setPositiveButton(
                                        if (checked.selectedAsset != null) CoreR.string.update_download_apk
                                        else CoreR.string.update_view_release
                                    ) { _, _ ->
                                        val asset = checked.selectedAsset
                                        if (asset != null) {
                                            downloadAndInstallUpdate(asset)
                                        } else {
                                            startActivity(Intent(Intent.ACTION_VIEW, checked.release.pageUrl.toUri()))
                                        }
                                    }
                                    .show()
                            }
                        }
                        false -> {
                            currentBinding.tvUpdateStatus.text = getString(
                                if (checked.fromCache) CoreR.string.update_cached_format else CoreR.string.update_latest_format, checked.release.tagName
                            )
                            if (showNoUpdate) android.widget.Toast.makeText(
                                requireContext(), CoreR.string.update_already_latest,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                        null -> {
                            currentBinding.tvUpdateStatus.text = getString(CoreR.string.update_version_uncomparable)
                            if (showNoUpdate) startActivity(Intent(Intent.ACTION_VIEW,
                                checked.release.pageUrl.toUri()))
                        }
                    }
                },
                onFailure = {
                    currentBinding.tvUpdateStatus.text = getString(CoreR.string.update_check_failed)
                    if (showNoUpdate) android.widget.Toast.makeText(
                        requireContext(), CoreR.string.update_check_failed,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }

    private fun downloadAndInstallUpdate(asset: app.fjj.stun.util.UpdateManager.Asset) {
        val appContext = requireContext().applicationContext
        if (!app.fjj.stun.util.UpdateInstaller.canInstallPackages(appContext)) {
            AlertDialog.Builder(requireContext())
                .setTitle(CoreR.string.update_available_title)
                .setMessage(CoreR.string.update_install_permission_required)
                .setNegativeButton(CoreR.string.close, null)
                .setPositiveButton(CoreR.string.update_allow_install) { _, _ ->
                    startActivity(app.fjj.stun.util.UpdateInstaller.createPermissionSettingsIntent(appContext))
                }
                .show()
            return
        }

        val workId = UpdateDownloadWorker.enqueue(appContext, asset)
        observeUpdateDownload(workId)
    }

    /**
     * Observe the durable WorkManager job from the current view. If the view is recreated,
     * the persisted work ID is reattached and a completed download is still offered for install.
     */
    private fun observeUpdateDownload(workId: java.util.UUID) {
        val appContext = requireContext().applicationContext
        val progress = android.app.ProgressDialog(requireContext()).apply {
            setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setMessage(getString(CoreR.string.update_downloading_apk))
            setCancelable(false)
            show()
        }
        val workManager = WorkManager.getInstance(appContext)
        val liveData = workManager.getWorkInfoByIdLiveData(workId)
        val observer = object : Observer<WorkInfo> {
            override fun onChanged(info: WorkInfo?) {
                if (info == null) return
                when (info.state) {
                    WorkInfo.State.ENQUEUED -> {
                        progress.setMessage(getString(CoreR.string.update_download_waiting_network))
                    }
                    WorkInfo.State.RUNNING -> {
                        val percent = info.progress.getInt(UpdateDownloadWorker.KEY_PROGRESS, 0)
                        progress.progress = percent
                        progress.setMessage(getString(CoreR.string.update_download_progress_format, percent))
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        liveData.removeObserver(this)
                        UpdateDownloadWorker.clearPendingWorkId(appContext, workId)
                        progress.dismiss()
                        val path = info.outputData.getString(UpdateDownloadWorker.KEY_OUTPUT_PATH)
                        if (path.isNullOrBlank()) {
                            android.widget.Toast.makeText(appContext, CoreR.string.update_download_failed, android.widget.Toast.LENGTH_LONG).show()
                            return
                        }
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    app.fjj.stun.util.UpdateInstaller.install(appContext, File(path))
                                }
                                android.widget.Toast.makeText(appContext, CoreR.string.update_install_started, android.widget.Toast.LENGTH_LONG).show()
                            } catch (error: Exception) {
                                android.widget.Toast.makeText(
                                    appContext,
                                    getString(CoreR.string.update_install_failed_format, error.localizedMessage ?: error.message ?: ""),
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                        liveData.removeObserver(this)
                        UpdateDownloadWorker.clearPendingWorkId(appContext, workId)
                        progress.dismiss()
                        android.widget.Toast.makeText(appContext, CoreR.string.update_download_failed, android.widget.Toast.LENGTH_LONG).show()
                    }
                    WorkInfo.State.BLOCKED -> {
                        progress.setMessage(getString(CoreR.string.update_download_waiting_network))
                    }
                }
            }
        }
        liveData.observe(viewLifecycleOwner, observer)
    }

    private fun showLicenseDialog() {
        licenseDialog?.dismiss()
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(CoreR.string.about_license)
            .setMessage(getString(CoreR.string.loading))
            .setNegativeButton(CoreR.string.close, null)
            .create()
        licenseDialog = dialog
        dialog.show()

        val appContext = requireContext().applicationContext
        val cacheFile = File(appContext.cacheDir, "license_cache.txt")
        licenseJob?.cancel()
        licenseJob = viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = URL("https://raw.githubusercontent.com/NNdroid/Stun/refs/heads/main/LICENSE.txt")
                        .openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 8000
                        connection.readTimeout = 8000
                        connection.setRequestProperty("User-Agent", "Stun-Android")
                        if (connection.responseCode !in 200..299) {
                            error("HTTP ${connection.responseCode}")
                        }
                        connection.inputStream.bufferedReader().use { it.readText() }
                            .also { cacheFile.writeText(it) }
                    } finally {
                        connection.disconnect()
                    }
                }.recoverCatching { error ->
                    StunLogger.e("AboutFragment", "Failed to load license from network", error)
                    if (cacheFile.exists()) cacheFile.readText() else throw error
                }
            }
            if (!dialog.isShowing) return@launch
            result.fold(
                onSuccess = { dialog.setMessage(it) },
                onFailure = { error ->
                    val msg = error.localizedMessage ?: error.message ?: getString(CoreR.string.error_unknown)
                    dialog.setMessage(getString(CoreR.string.error_license_load, msg))
                }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            requireContext(),
            installResultReceiver,
            IntentFilter(app.fjj.stun.util.UpdateInstallStatusReceiver.ACTION_INSTALL_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStop() {
        runCatching { requireContext().unregisterReceiver(installResultReceiver) }
        super.onStop()
    }

    override fun onDestroyView() {
        licenseJob?.cancel()
        licenseJob = null
        updateCheckJob?.cancel()
        updateCheckJob = null
        licenseDialog?.dismiss()
        licenseDialog = null
        super.onDestroyView()
        _binding = null
    }
}
