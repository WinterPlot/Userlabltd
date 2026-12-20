package io.mudapay.mobile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun jpeg(b: Bitmap, width: Int): String {
    val s = if (b.width > width) Bitmap.createScaledBitmap(b, width, b.height * width / b.width, true) else b
    val out = ByteArrayOutputStream()
    s.compress(Bitmap.CompressFormat.JPEG, 78, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

/** Front camera: guides the movements and keeps one photo per pose. Back camera: one photo of the ID. */
@Composable
private fun CameraStep(front: Boolean, onDone: (Map<String, String>) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    if (!allowed) { PrimaryButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth()); return }

    var step by remember { mutableIntStateOf(0) }
    val latest = remember { arrayOfNulls<Bitmap>(1) }
    val preview = remember { PreviewView(ctx) }
    DisposableEffect(front) {
        val executor = Executors.newSingleThreadExecutor()
        val detector = FaceDetection.getClient(FaceDetectorOptions.Builder()
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL).build())
        val shots = mutableMapOf<String, String>()
        var pose = 0
        var eyesShut = false
        var finished = false
        val future = ProcessCameraProvider.getInstance(ctx)
        val main = ContextCompat.getMainExecutor(ctx)
        future.addListener({
            val view = androidx.camera.core.Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { img ->
                try {
                    val m = Matrix().apply { postRotate(img.imageInfo.rotationDegrees.toFloat()) }
                    val raw = img.toBitmap()
                    val bmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                    latest[0] = bmp
                    if (front && !finished) {
                        val faces: List<Face> = Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0)))
                        val f = faces.singleOrNull()
                        if (f != null) {
                            val yaw = f.headEulerAngleY
                            val eyes = minOf(f.leftEyeOpenProbability ?: 1f, f.rightEyeOpenProbability ?: 1f)
                            val straight = yaw > -9 && yaw < 9
                            when (pose) {
                                0 -> if (straight && eyes > .6f) { shots["front"] = jpeg(bmp, 480); pose = 1 }
                                1 -> if (yaw > 25) { shots["left"] = jpeg(bmp, 480); pose = 2 }
                                2 -> if (yaw < -25) { shots["right"] = jpeg(bmp, 480); pose = 3 }
                                3 -> if (straight) {
                                    if (eyes < .25f) eyesShut = true
                                    else if (eyesShut && eyes > .7f) { finished = true; main.execute { onDone(shots.toMap()) } }
                                }
                            }
                            val now = pose
                            main.execute { step = now }
                        }
                    }
                } catch (_: Exception) {
                } finally { img.close() }
            }
            val p = future.get()
            p.unbindAll()
            p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, view, analysis)
        }, main)
        onDispose {
            if (future.isDone) future.get().unbindAll()
            executor.shutdown()
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(L(if (!front) "Place your ID card inside the picture" else listOf("Look straight at the camera", "Turn your head left", "Turn your head right", "Look straight and blink")[step]),
            color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(12.dp))
        AndroidView({ preview }, Modifier.fillMaxWidth().height(360.dp))
        Spacer(Modifier.height(12.dp))
        if (!front) PrimaryButton("Take photo", { latest[0]?.let { onDone(mapOf("id_card" to jpeg(it, 1000))) } }, Modifier.fillMaxWidth())
    }
}

/** recover = false: save or delete the selfie (signed in). recover = true: ask to get the account back. */
@Composable
fun SelfieDialog(recover: Boolean, prefillPhone: String = "", skippable: Boolean = false, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf(prefillPhone) }
    var password by remember { mutableStateOf("") }
    var stage by remember { mutableIntStateOf(0) }   // 0 form, 1 face, 2 ID
    var photos by remember { mutableStateOf(mapOf<String, String>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun send(path: String, withPhotos: Boolean) {
        busy = true; message = ""
        scope.launch {
            val body = JSONObject()
            if (recover) body.put("phone", phone.trim()).put("new_password", password) else body.put("password", password)
            if (withPhotos) photos.forEach { (k, v) -> body.put(k, v) }
            val r = Api.call("POST", path, body, auth = !recover)
            busy = false; stage = 0
            message = if (!r.ok) r.message else if (recover) "Request sent. We will review it, then you can log in with your new password."
                      else if (withPhotos) "Recovery selfie saved." else "Recovery selfie deleted."
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(L(if (recover) "Recover with selfie" else "Recovery selfie"), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            when (stage) {
                1 -> CameraStep(true) { shots -> photos = shots; if (recover) stage = 2 else send("/account/selfie", true) }
                2 -> CameraStep(false) { id -> photos = photos + id; stage = 0; send("/auth/recover/selfie", true) }
                else -> {
                    Text(L(if (recover) "Enter your number and a new password (10 characters or more). Then take a selfie and a photo of your ID."
                           else "If you lose access, we compare a new selfie with this one. Photos are stored on MudaPay servers and checked by our team."), color = Muted, fontSize = 14.sp)
                    if (recover) InputField(L("Phone number"), phone, { phone = it })
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(L(if (recover) "New password" else "Your password")) },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    if (message.isNotEmpty()) Text(L(message), color = Ink, fontWeight = FontWeight.Bold)
                    PrimaryButton("Start camera", {
                        if (password.isEmpty() || (recover && (phone.isBlank() || password.length < 10))) message = "Please fill in all the fields."
                        else { message = ""; stage = 1 }
                    }, Modifier.fillMaxWidth(), loading = busy)
                    if (!recover && !skippable) TextButton(onClick = { if (password.isEmpty()) message = "Enter your password first." else send("/account/selfie/delete", false) }, enabled = !busy) {
                        Text(L("Delete my selfie"), color = Danger)
                    }
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(L(if (skippable) "Skip for now" else "Close"), color = Muted) }
        }
    }
}

private fun prefs(ctx: Context) = ctx.getSharedPreferences("onboarding", 0)
fun offerSelfieLater(ctx: Context) = prefs(ctx).edit().putBoolean("selfie_offer", true).apply()

/** Shown once, at the first log in after creating an account: a full screen with two choices, Approve or Skip. */
@Composable
fun SelfieOffer() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(prefs(ctx).getBoolean("selfie_offer", false)) }
    var camera by remember { mutableStateOf(false) }
    fun finish() { show = false; camera = false; prefs(ctx).edit().remove("selfie_offer").apply() }
    if (!show) return
    if (camera) { SelfieDialog(false, skippable = true) { finish() }; return }
    val st = AuthTheme.s
    Dialog(onDismissRequest = { finish() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(st.accent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                Icon(MudaIcons.Person, null, tint = st.accent, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(26.dp))
            Text(L("Protect your account"), color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                L("Add a recovery selfie so you can get your account back if you ever lose your password. It takes a few seconds and you can change it later in Settings > Security."),
                color = Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(34.dp))
            PrimaryButton("Approve", { camera = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Text(L("Skip"), color = Muted, fontWeight = FontWeight.Bold)
            }
        }
    }
}
