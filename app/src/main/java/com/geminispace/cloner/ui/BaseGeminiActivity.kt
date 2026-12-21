package com.geminispace.cloner.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.geminispace.cloner.databinding.ActivityGeminiBinding
import com.geminispace.cloner.util.ProcessManager

abstract class BaseGeminiActivity : AppCompatActivity() {

    protected lateinit var binding: ActivityGeminiBinding

    private var slotId: Int = 1
    private var slotName: String = "Gemini"
    private var autoFreezeEnabled: Boolean = true
    private var freezeDelayMs: Long = 15_000L
    private var isDesktopMode: Boolean = false

    // Mencegah auto-freeze aktif saat pengguna sedang memilih file atau memberi izin mic
    private var isWaitingExternalDialog: Boolean = false

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var popupDialog: Dialog? = null

    private val freezeHandler = Handler(Looper.getMainLooper())
    private val autoFreezeRunnable = Runnable { freezeAndTerminateProcess() }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isWaitingExternalDialog = false
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@registerForActivityResult

        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            callback.onReceiveValue(null)
            return@registerForActivityResult
        }

        val data = result.data
        val uris = mutableListOf<Uri>()
        val clipData = data?.clipData
        if (clipData != null) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i).uri?.let { uris.add(it) }
            }
        } else {
            data?.data?.let { uris.add(it) }
        }

        if (uris.isNotEmpty()) {
            callback.onReceiveValue(uris.toTypedArray())
        } else {
            callback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, data))
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        isWaitingExternalDialog = false
        val request = pendingWebPermissionRequest ?: return@registerForActivityResult
        pendingWebPermissionRequest = null

        val grantedWebResources = mutableListOf<String>()
        for (resource in request.resources) {
            when (resource) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    if (results[Manifest.permission.RECORD_AUDIO] == true ||
                        hasPermission(Manifest.permission.RECORD_AUDIO)
                    ) {
                        grantedWebResources.add(resource)
                    }
                }
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    if (results[Manifest.permission.CAMERA] == true ||
                        hasPermission(Manifest.permission.CAMERA)
                    ) {
                        grantedWebResources.add(resource)
                    }
                }
            }
        }

        if (grantedWebResources.isNotEmpty()) {
            request.grant(grantedWebResources.toTypedArray())
        } else {
            request.deny()
            Toast.makeText(this, "Izin mikrofon/kamera ditolak", Toast.LENGTH_SHORT).show()
        }
    }

    private val freezeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ProcessManager.ACTION_FREEZE_ALL -> freezeAndTerminateProcess()
                ProcessManager.ACTION_FREEZE_SLOT -> {
                    val targetId = intent.getIntExtra(ProcessManager.EXTRA_SLOT_ID, -1)
                    if (targetId == slotId) freezeAndTerminateProcess()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGeminiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        readIntentExtras(intent)
        registerFreezeReceiver()
        setupToolbar()
        setupWebView()
        setupBackNavigation()

        if (savedInstanceState == null) {
            binding.webView.loadUrl(GEMINI_URL)
        } else {
            binding.webView.restoreState(savedInstanceState)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntentExtras(intent)
        binding.tvTitle.text = "$slotName (#$slotId)"
    }

    override fun onStart() {
        super.onStart()
        freezeHandler.removeCallbacks(autoFreezeRunnable)
    }

    override fun onStop() {
        super.onStop()
        CookieManager.getInstance().flush()
        if (autoFreezeEnabled && !isWaitingExternalDialog && !isChangingConfigurations) {
            freezeHandler.removeCallbacks(autoFreezeRunnable)
            freezeHandler.postDelayed(autoFreezeRunnable, freezeDelayMs)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onDestroy() {
        freezeHandler.removeCallbacks(autoFreezeRunnable)
        popupDialog?.dismiss()
        try {
            unregisterReceiver(freezeReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onDestroy()
    }

    private fun readIntentExtras(intent: Intent) {
        slotId = intent.getIntExtra(ProcessManager.EXTRA_SLOT_ID, 1)
        slotName = intent.getStringExtra(ProcessManager.EXTRA_SLOT_NAME) ?: "Gemini #$slotId"
        autoFreezeEnabled = intent.getBooleanExtra(ProcessManager.EXTRA_AUTO_FREEZE, true)
        val delaySec = intent.getIntExtra(ProcessManager.EXTRA_FREEZE_DELAY_SEC, 15)
        freezeDelayMs = delaySec * 1000L
    }

    private fun registerFreezeReceiver() {
        val filter = IntentFilter().apply {
            addAction(ProcessManager.ACTION_FREEZE_SLOT)
            addAction(ProcessManager.ACTION_FREEZE_ALL)
        }
        ContextCompat.registerReceiver(
            this,
            freezeReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun setupToolbar() {
        binding.tvTitle.text = "$slotName (#$slotId)"

        binding.btnBack.setOnClickListener {
            if (binding.webView.canGoBack()) {
                binding.webView.goBack()
            } else {
                finish()
            }
        }

        binding.btnReload.setOnClickListener {
            binding.webView.reload()
        }

        binding.btnDesktop.setOnClickListener {
            isDesktopMode = !isDesktopMode
            binding.webView.settings.userAgentString = buildCleanUserAgent(isDesktopMode)
            binding.btnDesktop.text = if (isDesktopMode) "Mobile" else "Desktop"
            binding.webView.reload()
        }

        binding.btnFreezeExit.setOnClickListener {
            Toast.makeText(this, "Slot #$slotId dibekukan", Toast.LENGTH_SHORT).show()
            freezeAndTerminateProcess()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val webView = binding.webView
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        configureWebSettings(webView.settings, isDesktopMode)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "http" || scheme == "https") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                CookieManager.getInstance().flush()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                binding.progressBar.progress = newProgress
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@BaseGeminiActivity.filePathCallback?.onReceiveValue(null)
                this@BaseGeminiActivity.filePathCallback = filePathCallback

                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    val acceptTypes = fileChooserParams?.acceptTypes
                        ?.filter { it.isNotBlank() && it.contains("/") }
                    if (!acceptTypes.isNullOrEmpty()) {
                        putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
                    }
                }

                return try {
                    isWaitingExternalDialog = true
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Pilih file untuk Gemini"))
                    true
                } catch (_: Exception) {
                    isWaitingExternalDialog = false
                    this@BaseGeminiActivity.filePathCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                runOnUiThread {
                    val neededAndroidPerms = mutableListOf<String>()
                    val directlyGrantable = mutableListOf<String>()

                    for (res in request.resources) {
                        when (res) {
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                    directlyGrantable.add(res)
                                } else {
                                    neededAndroidPerms.add(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.CAMERA)) {
                                    directlyGrantable.add(res)
                                } else {
                                    neededAndroidPerms.add(Manifest.permission.CAMERA)
                                }
                            }
                        }
                    }

                    if (neededAndroidPerms.isEmpty()) {
                        if (directlyGrantable.isNotEmpty()) {
                            request.grant(directlyGrantable.toTypedArray())
                        } else {
                            request.deny()
                        }
                    } else {
                        pendingWebPermissionRequest = request
                        isWaitingExternalDialog = true
                        permissionLauncher.launch(neededAndroidPerms.toTypedArray())
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val popupWebView = WebView(this@BaseGeminiActivity).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                configureWebSettings(popupWebView.settings, isDesktopMode)
                CookieManager.getInstance().setAcceptThirdPartyCookies(popupWebView, true)

                val dialog = Dialog(
                    this@BaseGeminiActivity,
                    android.R.style.Theme_DeviceDefault_NoActionBar
                ).apply {
                    setContentView(popupWebView)
                    setOnDismissListener {
                        popupWebView.destroy()
                    }
                }
                popupDialog?.dismiss()
                popupDialog = dialog

                popupWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView?,
                        req: WebResourceRequest?
                    ): Boolean {
                        return false
                    }
                }
                popupWebView.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView?) {
                        dialog.dismiss()
                    }
                }

                dialog.show()
                transport.webView = popupWebView
                resultMsg.sendToTarget()
                return true
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (url.startsWith("http")) {
                try {
                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                    val request = DownloadManager.Request(Uri.parse(url)).apply {
                        setMimeType(mimeType)
                        addRequestHeader("User-Agent", userAgent)
                        CookieManager.getInstance().getCookie(url)?.let { cookie ->
                            addRequestHeader("Cookie", cookie)
                        }
                        setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    }
                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(request)
                    Toast.makeText(this, "Mengunduh $fileName...", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Gagal mengunduh file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebSettings(settings: WebSettings, desktop: Boolean) {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.userAgentString = buildCleanUserAgent(desktop)
    }

    private fun buildCleanUserAgent(desktop: Boolean): String {
        if (desktop) {
            return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        }
        val defaultUa = WebSettings.getDefaultUserAgent(this)
        return defaultUa
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun freezeAndTerminateProcess() {
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        finishAndRemoveTask()
        Process.killProcess(Process.myPid())
    }

    companion object {
        private const val GEMINI_URL = "https://gemini.google.com/app"
    }
}
