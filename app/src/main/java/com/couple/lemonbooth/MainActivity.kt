package com.couple.lemonbooth

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LemonBoothApp()
        }
    }
}

@Composable
fun LemonBoothApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = Firebase.auth
    val db = Firebase.firestore

    var roomCode by remember { mutableStateOf("LEMON01") }
    var uid by remember { mutableStateOf<String?>(null) }

    var topBase64 by remember { mutableStateOf<String?>(null) }
    var bottomBase64 by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("EMPTY") }
    var isUploading by remember { mutableStateOf(false) }

    val dateKey = remember { LocalDate.now().format(DateTimeFormatter.ISO_DATE) }
    val dateLabel = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd")) }

    LaunchedEffect(Unit) {
        try {
            val result = auth.signInAnonymously().await()
            uid = result.user?.uid
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "알 수 없는 오류"
            Toast.makeText(context, "인증 실패: $msg", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(uid, roomCode, dateKey) {
        if (uid == null) {
            topBase64 = null
            bottomBase64 = null
            status = "EMPTY"
        }
    }

    DisposableEffect(uid, roomCode, dateKey) {
        val currentUid = uid
        val cleanRoom = roomCode.trim().uppercase()
        if (currentUid == null || cleanRoom.isBlank()) {
            onDispose { }
        } else {
            val docRef = db.collection("rooms").document("${cleanRoom}_$dateKey")
            val reg = docRef.addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    topBase64 = snap.getString("topPhoto")
                    bottomBase64 = snap.getString("bottomPhoto")
                    status = snap.getString("status") ?: "EMPTY"
                } else {
                    topBase64 = null
                    bottomBase64 = null
                    status = "EMPTY"
                }
            }
            onDispose { reg.remove() }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val currentUid = uid
        val cleanRoom = roomCode.trim().uppercase()
        if (currentUid == null || cleanRoom.isBlank() || uri == null) return@rememberLauncherForActivityResult

        scope.launch {
            isUploading = true
            try {
                val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
                if (bitmap == null) {
                    Toast.makeText(context, "이미지를 불러올 수 없어요", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val encoded = try {
                    LemonComposer.bitmapToCompressedBase64(bitmap)
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }

                val docRef = db.collection("rooms").document("${cleanRoom}_$dateKey")

                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val firstUid = snap.getString("firstUid")
                    if (!snap.exists() || firstUid.isNullOrBlank()) {
                        tx.set(
                            docRef,
                            mapOf(
                                "firstUid" to currentUid,
                                "topPhoto" to encoded,
                                "bottomPhoto" to null,
                                "status" to "WAITING_SECOND"
                            )
                        )
                    } else if (firstUid != currentUid && snap.getString("bottomPhoto") == null) {
                        tx.update(
                            docRef,
                            mapOf(
                                "bottomPhoto" to encoded,
                                "status" to "COMPLETED"
                            )
                        )
                    }
                    null
                }.await()
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "알 수 없는 오류"
                Toast.makeText(context, "업로드 실패: $msg", Toast.LENGTH_SHORT).show()
            } finally {
                isUploading = false
            }
        }
    }

    val topBitmap = remember(topBase64) { LemonComposer.base64ToBitmap(topBase64) }
    val bottomBitmap = remember(bottomBase64) { LemonComposer.base64ToBitmap(bottomBase64) }
    val composedBitmap = remember(topBitmap, bottomBitmap, status, dateLabel) {
        if (status == "COMPLETED") {
            LemonComposer.composeStrip(context, topBitmap, bottomBitmap, dateLabel)
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(
            value = roomCode,
            onValueChange = { roomCode = it.uppercase().trim() },
            label = { Text("커플 방 코드", color = Color.White) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .aspectRatio(3f / 4f)
                .background(Color.Black)
        ) {
            if (composedBitmap != null) {
                Image(
                    bitmap = composedBitmap.asImageBitmap(),
                    contentDescription = "완성된 레몬 2칸 프레임",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val isWaitingSecond = status == "WAITING_SECOND"
                val topLabel = if (isWaitingSecond) "업로드 완료!" else "위 칸 (선착순)"
                val bottomLabel = if (isWaitingSecond) "대기중!" else "아래 칸"

                Column(Modifier.fillMaxSize()) {
                    SlotPreview(
                        bitmap = topBitmap,
                        dimmed = isWaitingSecond,
                        label = topLabel,
                        modifier = Modifier.weight(1f)
                    )
                    SlotPreview(
                        bitmap = bottomBitmap,
                        dimmed = isWaitingSecond,
                        label = bottomLabel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (status == "COMPLETED" && composedBitmap != null) {
            Button(
                onClick = {
                    val saved = LemonComposer.saveToGallery(context, composedBitmap, "lemon_$dateKey")
                    val toastText = if (saved) "갤러리에 저장했어!" else "저장 실패"
                    Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("완성본 갤러리에 저장")
            }
        } else {
            Button(
                onClick = { picker.launch("image/*") },
                enabled = !isUploading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isUploading) "업로드 중..." else "오늘 셀카 올리기")
            }
        }
    }
}

@Composable
private fun SlotPreview(
    bitmap: Bitmap?,
    dimmed: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(6.dp)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (dimmed || bitmap == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
