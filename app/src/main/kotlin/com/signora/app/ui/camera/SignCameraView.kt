package com.signora.app.ui.camera

import androidx.compose.foundation.layout.widthIn
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

/** Что сейчас с камерой. Экран урока показывает «Я готов» только в [Streaming]. */
enum class CameraStatus { NoPermission, Starting, Streaming, Failed }

/**
 * Превью фронтальной камеры (CameraX) + поток кадров для распознавателя.
 *
 * Кадры обрабатываются только на телефоне и никуда не отправляются.
 * [onFrame] вызывается в фоновом потоке для каждого кадра, когда [analyzing] = true.
 * Bitmap действует только во время вызова: после него он освобождается (recycle), не храните его.
 *
 * Важно (причина чёрного экрана в 0.2.0): камера должна быть привязана ровно один раз.
 * Этот компонент отвязывает только СВОИ use case (unbind), а не все (unbindAll),
 * и показывает понятную ошибку, если поток кадров не пошёл.
 */
@Composable
fun SignCameraView(
    analyzing: Boolean,
    onFrame: (Bitmap, Long, Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Сообщает текущее состояние камеры. */
    onStatusChange: (CameraStatus) -> Unit = {},
    /**
     * «Пропустить задание» прямо в блоке камеры, когда она недоступна:
     * иначе кнопка оказывалась ниже края экрана и человек упирался в тупик.
     */
    onSkip: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasPermission()) }
    // true = пользователь отказал так, что Android больше не покажет системный запрос.
    var blocked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        blocked = !ok && context.findActivity()
            ?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }

    // Вернулись из настроек телефона: перепроверяем разрешение.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = hasPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var status by remember { mutableStateOf(CameraStatus.Starting) }
    val shown = if (granted) status else CameraStatus.NoPermission
    val currentOnStatus by rememberUpdatedState(onStatusChange)
    LaunchedEffect(shown) { currentOnStatus(shown) }

    if (!granted) {
        CameraMessage(
            modifier = modifier,
            text = if (blocked) stringResource(R.string.camera_blocked) else stringResource(R.string.camera_ask),
            primary = if (blocked) stringResource(R.string.camera_open_settings) to { context.openAppSettings() }
            else stringResource(R.string.camera_allow) to { launcher.launch(Manifest.permission.CAMERA) },
            secondary = onSkip?.let { stringResource(R.string.camera_skip_task) to it },
        )
        return
    }

    val currentAnalyzing by rememberUpdatedState(analyzing)
    val currentOnFrame by rememberUpdatedState(onFrame)
    var attempt by remember { mutableIntStateOf(0) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // TextureView: корректно работает внутри Compose (скругления, анимации, прокрутка).
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner, attempt) {
        status = CameraStatus.Starting
        val executor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
        analysis.setAnalyzer(executor) { image ->
            image.use {
                if (currentAnalyzing) {
                    // Кадр обрабатывается синхронно: после onFrame bitmap не нужен, освобождаем сразу.
                    val bitmap = it.toBitmap()
                    try {
                        currentOnFrame(bitmap, it.imageInfo.timestamp / 1_000_000, it.imageInfo.rotationDegrees)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
        val streamObserver = Observer<PreviewView.StreamState> { s ->
            if (s == PreviewView.StreamState.STREAMING) status = CameraStatus.Streaming
        }
        var cameraStateSource: androidx.lifecycle.LiveData<CameraState>? = null
        val cameraStateObserver = Observer<CameraState> { s ->
            if (s.error != null && s.error?.type == CameraState.ErrorType.CRITICAL) status = CameraStatus.Failed
        }
        previewView.previewStreamState.observe(lifecycleOwner, streamObserver)
        // Экран ушёл раньше, чем CameraX успел подготовиться: камеру не привязываем,
        // иначе она осталась бы включённой у Activity после ухода с задания.
        var disposed = false

        providerFuture.addListener({
            if (disposed) return@addListener
            runCatching {
                val p = providerFuture.get().also { provider = it }
                val selector = if (p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA))
                    CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                preview.surfaceProvider = previewView.surfaceProvider
                val camera = p.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                cameraStateSource = camera.cameraInfo.cameraState.also { it.observe(lifecycleOwner, cameraStateObserver) }
            }.onFailure { status = CameraStatus.Failed }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            previewView.previewStreamState.removeObserver(streamObserver)
            cameraStateSource?.removeObserver(cameraStateObserver)
            // Отвязываем только свои use case, чтобы не выключить камеру у других экранов.
            runCatching { provider?.unbind(preview, analysis) }
            analysis.clearAnalyzer()
            executor.shutdown()
        }
    }

    // Если за 8 секунд картинка не пошла, не держим пользователя перед чёрным экраном.
    LaunchedEffect(attempt) {
        delay(8_000)
        if (status == CameraStatus.Starting) status = CameraStatus.Failed
    }

    val previewCd = stringResource(R.string.camera_preview_cd)
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = previewCd },
        )
        when (status) {
            CameraStatus.Starting -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.camera_starting), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CameraStatus.Failed -> CameraMessage(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                text = stringResource(R.string.camera_failed),
                primary = stringResource(R.string.camera_retry) to { attempt++ },
                secondary = onSkip?.let { stringResource(R.string.camera_skip_task) to it },
            )
            else -> Unit
        }
    }
}

@Composable
private fun CameraMessage(modifier: Modifier, text: String, primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>? = null) {
    Column(
        modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        PrimaryButton(primary.first, primary.second, Modifier.widthIn(max = 320.dp))
        secondary?.let {
            Spacer(Modifier.height(8.dp))
            SecondaryButton(it.first, it.second, Modifier.widthIn(max = 320.dp))
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
