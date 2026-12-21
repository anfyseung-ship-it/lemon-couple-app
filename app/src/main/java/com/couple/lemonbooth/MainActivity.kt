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
            Toast.makeText(context, "인증 실패: ${e.message}", Toast.LENGTH_SHORT).show()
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
                    Unit
                }.await()
            } catch (e: Exception) {
                Toast.makeText(context,
