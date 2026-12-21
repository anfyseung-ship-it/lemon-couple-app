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
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val FIXED_ROOM_CODE = "COUPLE_01"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LemonBoothApp()
        }
    }
}

private fun currentResetDateKey(): String {
    // 매일 아침 8시 기준으로 하루가 넘어가도록 8시간을 빼서 날짜 키를 계산
    val cycleDate = LocalDateTime.now().minusHours(8).toLocalDate()
    return cycleDate.format(DateTimeFormatter.ISO_DATE)
}

private fun currentResetDateLabel(): String {
    val cycleDate = LocalDateTime.now().minusHours(8).toLocalDate()
    return cycleDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
}

@Composable
fun LemonBoothApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = Firebase.auth
    val db = Firebase.firestore

    var uid by remember { mutableStateOf<String?>(null) }

    var topBase64 by remember { mutableStateOf<String?>(null) }
    var bottomBase64 by remember { mutableStateOf<String?>(null) }
    var firstUid by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("EMPTY") }
    var isUploading by remember { mutableStateOf(false) }

    val dateKey = remember { currentResetDateKey() }
    val dateLabel = remember { currentResetDateLabel() }
    val docId = "${FIXED_ROOM_CODE}_$dateKey"

    LaunchedEffect(Unit) {
        try {
            val result = auth.signInAnonymously().await()
            uid = result.user?.uid
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "알 수 없는 오류"
            Toast.makeText(context, "인증 실패: $msg", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(uid, docId) {
        if (uid == null) {
            topBase64 = null
            bottomBase64 = null
            firstUid = null
            status = "EMPTY"
        }
    }

    DisposableEffect(uid, docId) {
        val currentUid = uid
        if (currentUid == null) {
            onDispose { }
        } else {
            val docRef = db.collection("rooms").document(docId)
            val reg = docRef.addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    topBase64 = snap.getString("topPhoto")
                    bottomBase64 = snap.getString("bottomPhoto")
                    firstUid = snap.getString("firstUid")
                    status = snap.getString("status") ?: "EMPTY"
                } else {
                    topBase64 = null
                    bottomBase64 = null
                    firstUid = null
                    status = "EMPTY"
                }
            }
            onDispose { reg.remove() }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val currentUid = uid
        if (currentUid == null || uri == null) return@rememberLauncherForActivityResult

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

                val docRef = db.collection("rooms").document(docId)

                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val existingFirstUid = snap.getString("firstUid")
                    if (!snap.exists() || existingFirstUid.isNullOrBlank()) {
                        tx.set(
                            docRef,
                            mapOf(
                                "firstUid" to currentUid,
                                "topPhoto" to encoded,
                                "bottomPhoto" to null,
                                "status" to "WAITING_SECOND"
                            )
                        )
                    } else if (existingFirstUid != currentUid && snap.getString("bottomPhoto") == null) {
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

    val isCompleted = status == "COMPLETED"
    val topBitmap = remember(topBase64, isCompleted) {
        if (isCompleted) LemonComposer.base64ToBitmap(topBase64) else null
    }
    val bottomBitmap = remember(bottomBase64, isCompleted) {
        if (isCompleted) LemonComposer.base64ToBitmap(bottomBase64) else null
    }
    val composedBitmap = remember(topBitmap, bottomBitmap, isCompleted, dateLabel) {
        if (isCompleted && topBitmap != null && bottomBitmap != null) {
            LemonComposer.composeStrip(context, topBitmap, bottomBitmap, dateLabel)
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "LEMONBOOTH · $dateLabel",
            color = Color(0xFFFFEB3B),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "매일 오전 8시 초기화",
            color = Color(0xFFBDBDBD),
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))

        // 인생네컷처럼 세로로 길쭉한 스트립 비율
        Box(
            modifier = Modifier
                .weight(1f)
                .aspectRatio(9f / 22f)
                .background(Color(0xFF1C1C1C)),
            contentAlignment = Alignment.Center
        ) {
            if (composedBitmap != null) {
                Image(
                    bitmap = composedBitmap.asImageBitmap(),
                    contentDescription = "완성된 레몬 인생네컷 프레임",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val isWaitingSecond = status == "WAITING_SECOND"
                val iUploadedFirst = isWaitingSecond && uid != null && uid == firstUid

                Column(Modifier.fillMaxSize()) {
                    BlindSlot(
                        isHidden = isWaitingSecond,
                        label = when {
                            !isWaitingSecond -> "위 칸 (오늘 첫 컷)"
                            iUploadedFirst -> "업로드 완료\n상대방 기다리는 중"
                            else -> "상대방 업로드 완료\n내 컷을 올려줘!"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    BlindSlot(
                        isHidden = true,
                        label = if (isWaitingSecond) "비공개 대기중" else "아래 칸",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (isCompleted && composedBitmap != null) {
            Button(
                onClick = {
                    val saved = LemonComposer.saveToGallery(context, composedBitmap, "lemon_$dateKey")
                    val toastText = if (saved) "갤러리에 저장했어!" else "저장 실패"
                    Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFEB3B),
                    contentColor = Color(0xFF121212)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("완성본 갤러리에 저장", fontWeight = FontWeight.Bold)
            }
        } else {
            val alreadyUploadedMine = status == "WAITING_SECOND" && uid != null && uid == firstUid
            Button(
                onClick = { picker.launch("image/*") },
                enabled = !isUploading && !alreadyUploadedMine,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFEB3B),
                    contentColor = Color(0xFF121212),
                    disabledContainerColor = Color(0xFF3A3A3A),
                    disabledContentColor = Color(0xFFE0E0E0)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = when {
                        isUploading -> "업로드 중..."
                        alreadyUploadedMine -> "오늘 컷 완료 (상대방 대기)"
                        else -> "오늘 셀카 올리기"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BlindSlot(
    isHidden: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isHidden) Color(0xFF383838) else Color(0xFF242424)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color(0xFFF5F5F5),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
