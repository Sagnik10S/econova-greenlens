package com.example.econovagreenlens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.econovagreenlens.theme.EcoNovaGreenLensTheme

enum class WebStatus { LOADING, SUCCESS, ERROR }

class MainActivity : ComponentActivity() {
    var filePathCallback: ValueCallback<Array<Uri>>? = null
    var cameraPermissionCallback: ((Boolean) -> Unit)? = null

    // Launcher for file uploads (onShowFileChooser)
    val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val results = if (result.resultCode == Activity.RESULT_OK) {
            val dataString = result.data?.dataString
            val clipData = result.data?.clipData
            if (clipData != null) {
                val uris = Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
                uris
            } else if (dataString != null) {
                arrayOf(Uri.parse(dataString))
            } else {
                null
            }
        } else {
            null
        }
        filePathCallback?.onReceiveValue(results)
        filePathCallback = null
    }

    // Launcher for camera/audio permission requests (onPermissionRequest)
    val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[android.Manifest.permission.CAMERA] ?: false
        cameraPermissionCallback?.invoke(cameraGranted)
        cameraPermissionCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EcoNovaGreenLensTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A180E) // Dark botanical background
                ) {
                    AppScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen() {
    val context = LocalContext.current
    val mainActivity = context as MainActivity
    val sharedPrefs = remember { context.getSharedPreferences("econova_settings", Context.MODE_PRIVATE) }
    
    // Request permissions at app startup
    val startupPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[android.Manifest.permission.CAMERA] ?: false
        val audioGranted = permissions[android.Manifest.permission.RECORD_AUDIO] ?: false
        android.util.Log.d("EcoNovaPermissions", "Startup Permissions - Camera: $cameraGranted, Audio: $audioGranted")
    }

    LaunchedEffect(Unit) {
        startupPermissionsLauncher.launch(
            arrayOf(
                android.Manifest.permission.CAMERA,
                android.Manifest.permission.RECORD_AUDIO
            )
        )
    }
    
    // Server URL management
    var serverUrl by remember { 
        mutableStateOf(sharedPrefs.getString("server_url", "http://127.0.0.1:9000") ?: "http://127.0.0.1:9000") 
    }
    
    var webStatus by remember { mutableStateOf(WebStatus.LOADING) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Intercept back button to navigate in WebView history if possible
    BackHandler(enabled = webStatus == WebStatus.SUCCESS && webViewInstance?.canGoBack() == true) {
        webViewInstance?.goBack()
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A180E))) {
        // 1. Native WebView container
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    
                    // Hardware Acceleration for smooth animations
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = true
                        allowContentAccess = true
                        databaseEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        mediaPlaybackRequiresUserGesture = false
                        userAgentString = "$userAgentString EcoNovaAndroidWrapper/1.0"
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            android.util.Log.d("EcoNovaWebView", "onPageStarted: $url")
                            super.onPageStarted(view, url, favicon)
                            if (webStatus != WebStatus.ERROR) {
                                webStatus = WebStatus.LOADING
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            android.util.Log.d("EcoNovaWebView", "onPageFinished: $url")
                            super.onPageFinished(view, url)
                            if (webStatus != WebStatus.ERROR) {
                                webStatus = WebStatus.SUCCESS
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            android.util.Log.e("EcoNovaWebView", "onReceivedError: ${error?.description} for ${request?.url}")
                            if (request?.isForMainFrame == true) {
                                webStatus = WebStatus.ERROR
                                errorMessage = error?.description?.toString() ?: "Cannot connect to server."
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val url = request?.url?.toString() ?: return false
                            if (url.startsWith("http://") || url.startsWith("https://")) {
                                return false // Load inside WebView
                            }
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                ctx.startActivity(intent)
                            } catch (e: Exception) {
                                // No app to handle the protocol
                            }
                            return true
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val requestedResources = request.resources
                            val hasCamera = requestedResources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                            val hasAudio = requestedResources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)

                            val permissionsToRequest = mutableListOf<String>()
                            if (hasCamera) {
                                permissionsToRequest.add(android.Manifest.permission.CAMERA)
                            }
                            if (hasAudio) {
                                permissionsToRequest.add(android.Manifest.permission.RECORD_AUDIO)
                            }

                            if (permissionsToRequest.isEmpty()) {
                                request.grant(requestedResources)
                                return
                            }

                            val neededPermissions = permissionsToRequest.filter {
                                androidx.core.content.ContextCompat.checkSelfPermission(mainActivity, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            }

                            if (neededPermissions.isEmpty()) {
                                mainActivity.runOnUiThread {
                                    request.grant(requestedResources)
                                }
                            } else {
                                mainActivity.cameraPermissionCallback = { isGranted ->
                                    if (isGranted) {
                                        mainActivity.runOnUiThread {
                                            request.grant(requestedResources)
                                        }
                                    } else {
                                        mainActivity.runOnUiThread {
                                            request.deny()
                                        }
                                    }
                                }
                                mainActivity.requestPermissionsLauncher.launch(neededPermissions.toTypedArray())
                            }
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            mainActivity.filePathCallback?.onReceiveValue(null)
                            mainActivity.filePathCallback = filePathCallback

                            val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }

                            try {
                                mainActivity.fileChooserLauncher.launch(intent)
                            } catch (e: Exception) {
                                mainActivity.filePathCallback?.onReceiveValue(null)
                                mainActivity.filePathCallback = null
                                return false
                            }
                            return true
                        }
                    }

                    webViewInstance = this
                    loadUrl(serverUrl)
                }
            },
            update = { webView ->
                // No-op. URL loading is explicitly triggered via settings change or retry button to prevent loading loops.
            }
        )

        // 2. Pulse Loading/Splash screen
        if (webStatus == WebStatus.LOADING) {
            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
            val pulseScale by infiniteTransition.animateFloat(
                initialValue = 0.95f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "scale"
            )
            val pulseAlpha by infiniteTransition.animateFloat(
                initialValue = 0.6f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A180E)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Modern styled leaf-colored indicator
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(72.dp)
                            .scale(pulseScale)
                            .alpha(pulseAlpha),
                        color = Color(0xFF40916C),
                        strokeWidth = 4.dp
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "EcoNova GreenLens",
                        color = Color(0xFFE8F5E9),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif,
                        modifier = Modifier.alpha(pulseAlpha)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Connecting to environmental stack...",
                        color = Color(0xFFA3B18A),
                        fontSize = 14.sp,
                        fontFamily = FontFamily.SansSerif
                    )
                }
            }
        }

        // 3. Custom Error Screen
        if (webStatus == WebStatus.ERROR) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A180E))
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "⚠",
                        fontSize = 54.sp,
                        color = Color(0xFFE63946),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Connection Failed",
                        color = Color(0xFFE8F5E9),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = errorMessage ?: "Unable to establish contact with the frontend server.",
                        color = Color(0xFFA3B18A),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Attempted URL: $serverUrl",
                        color = Color(0xFF40916C),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    
                    // Action Buttons
                    Button(
                        onClick = {
                            webStatus = WebStatus.LOADING
                            webViewInstance?.loadUrl(serverUrl)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B4332)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Retry Connection", color = Color(0xFFE8F5E9), fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showSettingsDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFA3B18A)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Configure Server URL")
                    }
                }
            }
        }

        // 4. Subtle Floating Gear button for Settings
        if (webStatus == WebStatus.SUCCESS) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                FloatingActionButton(
                    onClick = { showSettingsDialog = true },
                    containerColor = Color(0xFF1B4332).copy(alpha = 0.5f),
                    contentColor = Color(0xFFE8F5E9),
                    modifier = Modifier.size(44.dp)
                ) {
                    Text(
                        text = "⚙",
                        fontSize = 20.sp,
                        color = Color(0xFFE8F5E9),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // 5. Config/Settings Dialog
        if (showSettingsDialog) {
            var inputUrl by remember { mutableStateOf(serverUrl) }
            AlertDialog(
                onDismissRequest = { showSettingsDialog = false },
                title = {
                    Text(
                        text = "Stack Server Settings",
                        color = Color(0xFFE8F5E9),
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Set the URL of your EcoNova GreenLens frontend stack (e.g. local loopback, local network IP, or ngrok tunnel URL):",
                            color = Color(0xFFA3B18A),
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = { inputUrl = it },
                            label = { Text("Server URL", color = Color(0xFFA3B18A)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF40916C),
                                unfocusedBorderColor = Color(0xFF1B4332),
                                focusedLabelColor = Color(0xFF40916C),
                                focusedTextColor = Color(0xFFE8F5E9),
                                unfocusedTextColor = Color(0xFFE8F5E9)
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (inputUrl.isNotBlank()) {
                                serverUrl = inputUrl.trim()
                                sharedPrefs.edit().putString("server_url", serverUrl).apply()
                                showSettingsDialog = false
                                webStatus = WebStatus.LOADING
                                webViewInstance?.loadUrl(serverUrl)
                            }
                        }
                    ) {
                        Text("Save & Connect", color = Color(0xFF40916C), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSettingsDialog = false }) {
                        Text("Cancel", color = Color(0xFFA3B18A))
                    }
                },
                containerColor = Color(0xFF0D2417),
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}
