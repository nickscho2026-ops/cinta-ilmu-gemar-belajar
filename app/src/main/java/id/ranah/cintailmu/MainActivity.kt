package id.ranah.cintailmu

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import java.security.MessageDigest
import java.util.UUID

private val Navy = Color(0xFF18345B)
private val Blue = Color(0xFF3478E5)
private val Page = Color(0xFFF4F8FF)
private val Sunshine = Color(0xFFFFF2CC)
private val subjects = listOf("Bahasa Indonesia", "Matematika", "Pendidikan Pancasila", "Seni dan Budaya", "PJOK")

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CintaIlmuApp(::authenticateTeacher) }
    }

    private fun authenticateTeacher(onResult: (Boolean, String) -> Unit) {
        val manager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(false, "Aktifkan sidik jari atau wajah di pengaturan keamanan HP.")
            return
        }
        val prompt = BiometricPrompt(this, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true, "")
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false, errString.toString())
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Verifikasi Guru")
                .setSubtitle("Gunakan sidik jari atau wajah")
                .setAllowedAuthenticators(authenticators)
                .setNegativeButtonText("Batal")
                .build()
        )
    }
}

private fun studentEmail(id: String) = "${id.trim().lowercase()}@siswa.cintailmu.app"
private fun studentPassword(id: String, pin: String) = "$pin#${id.trim().lowercase()}"
private fun pinHash(pin: String) = MessageDigest.getInstance("SHA-256")
    .digest(pin.toByteArray()).joinToString("") { "%02x".format(it) }

@Composable
private fun CintaIlmuApp(biometric: ((Boolean, String) -> Unit) -> Unit) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    var page by remember { mutableStateOf("login") }
    var role by remember { mutableStateOf("siswa") }
    var userId by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val functions = remember { FirebaseFunctions.getInstance("asia-southeast2") }
    var message by remember { mutableStateOf("") }
    var studentName by remember { mutableStateOf("") }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, onPrimary = Color.White, secondary = Color(0xFF16A085), background = Page, surface = Color.White, onSurface = Navy), shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp))) {
        Surface(Modifier.fillMaxSize(), color = Page) {
            when (page) {
                "login" -> LoginScreen(
                    role, { role = it; message = "" }, userId, { userId = it },
                    pin, { pin = it }, email, { email = it }, password, { password = it }, message,
                    onStudentLogin = {
                        auth.signInWithEmailAndPassword(studentEmail(userId), studentPassword(userId, pin))
                            .addOnSuccessListener { result ->
                                val uid = result.user?.uid ?: return@addOnSuccessListener
                                db.collection("users").document(uid).get().addOnSuccessListener { profile ->
                                    if (profile.getString("role") == "siswa") {
                                        studentName = profile.getString("nama") ?: userId
                                        page = "student"; message = ""; pin = ""
                                    } else { auth.signOut(); message = "Akun siswa tidak ditemukan." }
                                }.addOnFailureListener { message = "Gagal membaca profil: ${it.localizedMessage}" }
                            }.addOnFailureListener { message = "User ID atau PIN salah. Periksa kembali." }
                    },
                    onTeacherLogin = {
                        val current = auth.currentUser
                        if (current != null) {
                            db.collection("users").document(current.uid).get().addOnSuccessListener { profile ->
                                if (profile.getString("role") == "guru") {
                                    biometric { ok, error -> if (ok) page = "teacher" else message = error }
                                } else { auth.signOut(); message = "Masuk dengan akun guru terlebih dahulu." }
                            }.addOnFailureListener { message = "Tidak dapat memeriksa akun guru." }
                        } else if (email.isBlank() || password.isBlank()) {
                            message = "Masukkan email dan password Firebase guru untuk aktivasi pertama."
                        } else {
                            auth.signInWithEmailAndPassword(email.trim(), password)
                                .addOnSuccessListener { result ->
                                    val uid = result.user?.uid ?: return@addOnSuccessListener
                                    db.collection("users").document(uid).get().addOnSuccessListener { profile ->
                                        if (profile.getString("role") == "guru") {
                                            biometric { ok, error -> if (ok) page = "teacher" else message = error }
                                        } else {
                                            auth.signOut()
                                            message = "Akun ini belum didaftarkan sebagai guru. Minta admin mengaktifkan akun guru."
                                        }
                                    }.addOnFailureListener { auth.signOut(); message = "Tidak dapat memverifikasi akun guru." }
                                }.addOnFailureListener { message = "Login Firebase gagal. Periksa email dan password." }
                        }
                    }
                )
                "teacher" -> TeacherScreen(
                    db = db,
                    onCreateStudent = { id, name, studentPin, done ->
                        createStudentAccount(context, id, name, studentPin) { ok, info -> done(ok, info) }
                    },
                    onLogout = { auth.signOut(); page = "login"; role = "siswa"; email = ""; password = "" }
                )
                "student" -> StudentScreen(
                    db = db, storage = FirebaseStorage.getInstance(), functions = functions, studentName = studentName,
                    uid = auth.currentUser?.uid ?: "",
                    onLogout = { auth.signOut(); page = "login"; userId = ""; pin = "" }
                )
            }
        }
    }
}

private fun createStudentAccount(
    context: android.content.Context, id: String, name: String, pin: String,
    done: (Boolean, String) -> Unit
) {
    try {
        val appName = "studentCreator"
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == appName }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, appName)
        val secondaryAuth = FirebaseAuth.getInstance(app)
        secondaryAuth.createUserWithEmailAndPassword(studentEmail(id), studentPassword(id, pin))
            .addOnSuccessListener { result ->
                val uid = result.user?.uid ?: run { done(false, "UID siswa tidak tersedia."); return@addOnSuccessListener }
                FirebaseFirestore.getInstance().collection("users").document(uid).set(
                    mapOf("role" to "siswa", "userId" to id.trim(), "nama" to name.trim(),
                        "pinHash" to pinHash(pin), "createdAt" to FieldValue.serverTimestamp())
                ).addOnSuccessListener {
                    secondaryAuth.signOut()
                    done(true, "Akun siswa berhasil dibuat.")
                }.addOnFailureListener { error ->
                    result.user?.delete()
                    secondaryAuth.signOut()
                    done(false, "Gagal menyimpan profil siswa: ${error.localizedMessage}")
                }
            }.addOnFailureListener { done(false, "Gagal membuat akun: ${it.localizedMessage}") }
    } catch (error: Exception) {
        done(false, "Firebase belum siap: ${error.localizedMessage}")
    }
}

@Composable
private fun LoginScreen(
    role: String, onRole: (String) -> Unit, userId: String, onUserId: (String) -> Unit,
    pin: String, onPin: (String) -> Unit, email: String, onEmail: (String) -> Unit,
    password: String, onPassword: (String) -> Unit, message: String,
    onStudentLogin: () -> Unit, onTeacherLogin: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0878F9)),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("🌈 🌈 🌈", fontSize = 33.sp)
                Text("Cinta Ilmu", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Black)
                Text("Gemar Belajar", color = Color(0xFFFFE0F0), fontSize = 27.sp, fontWeight = FontWeight.Black)
                Surface(color = Color(0xFFFFD94F), shape = RoundedCornerShape(50)) {
                    Text("KELAS 2 SD", modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                        color = Navy, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
                Spacer(Modifier.height(3.dp))
                Text("👦🏻       📚       👧🏻", fontSize = 48.sp)
                Text("Belajar Hari Ini, Untuk Masa Depan Kita",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text("🌳  🌼  🏫  🌼  🌳", fontSize = 23.sp)
            }
        }

        Text("⭐ PETUALANGAN BELAJAR DIMULAI ⭐", color = Navy,
            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(27.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("Ayo mulai belajar! 🚀", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Button(
                    onClick = { onRole("siswa") },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (role == "siswa") Color(0xFF0878F9) else Color(0xFFB9D9FF),
                        contentColor = if (role == "siswa") Color.White else Navy
                    )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🎓", fontSize = 25.sp)
                        Column {
                            Text("Login Siswa", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("Mulai belajar yuk!", fontSize = 11.sp)
                        }
                    }
                }
                Button(
                    onClick = { onRole("guru") },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (role == "guru") Color(0xFFFF941F) else Color(0xFFFFE3BD),
                        contentColor = if (role == "guru") Color.White else Navy
                    )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("👩‍🏫", fontSize = 25.sp)
                        Column {
                            Text("Login Guru", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("Akses dengan biometrik", fontSize = 11.sp)
                        }
                    }
                }

                if (role == "siswa") {
                    Text("Masukkan User ID dan PIN dari guru", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    OutlinedTextField(
                        userId, onUserId, label = { Text("User ID") }, singleLine = true,
                        leadingIcon = { Text("👤") }, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        pin, onPin, label = { Text("PIN 4–8 angka") }, singleLine = true,
                        leadingIcon = { Text("🔒") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                    )
                    Button(
                        onClick = onStudentLogin,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) { Text("Masuk  ➜", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
                } else {
                    Text("Guru masuk dengan akun Firebase saat aktivasi pertama, lalu menggunakan sidik jari atau wajah.",
                        color = Navy, fontSize = 13.sp)
                    OutlinedTextField(
                        email, onEmail, label = { Text("Email guru (aktivasi pertama)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    )
                    OutlinedTextField(
                        password, onPassword, label = { Text("Password Firebase") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                    )
                    Button(
                        onClick = onTeacherLogin,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF941F))
                    ) { Text("🔐  Verifikasi Guru", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
                }
                if (message.isNotBlank()) {
                    Surface(color = Color(0xFFFFE8E8), shape = RoundedCornerShape(12.dp)) {
                        Text(message, modifier = Modifier.padding(11.dp), color = Color(0xFFB3261E), fontSize = 13.sp)
                    }
                }
            }
        }
        Text("💡 Rajin belajar • Berani mencoba • Pantang menyerah!", color = Navy,
            fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("📹 By Ranah CCTV Bukittinggi", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
@Composable
private fun TeacherScreen(
    db: FirebaseFirestore,    onCreateStudent: (String, String, String, (Boolean, String) -> Unit) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val dashboardListState = rememberLazyListState()
    val dashboardScope = rememberCoroutineScope()
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf(subjects.first()) }
    var semester by remember { mutableStateOf("1") }
    var questionTitle by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var optionA by remember { mutableStateOf("") }
    var optionB by remember { mutableStateOf("") }
    var optionC by remember { mutableStateOf("") }
    var optionD by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var submissions by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var teacherMaterials by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var teacherQuestions by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    val reportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            try {
                createLearningReport(context, uri, submissions, teacherQuestions)
                status = "Laporan PDF lengkap berhasil dibuat."
            } catch (e: Exception) { status = "Gagal membuat PDF: ${e.localizedMessage}" }
        }
    }
    var editQuestionId by remember { mutableStateOf<String?>(null) }
    var editMaterialId by remember { mutableStateOf<String?>(null) }
    var selectedSubmissionSubject by remember { mutableStateOf("Semua") }

    LaunchedEffect(Unit) {
        // Materi dan latihan pengenalan otomatis tersedia saat guru pertama kali membuka aplikasi.
        db.collection("materi").limit(1).get().addOnSuccessListener { existing ->
            if (existing.isEmpty) {
                val starterMaterials = listOf(
                    listOf("materi_bindo_01", "Mengenal Kalimat Sederhana", "Bahasa Indonesia",
                        "Kalimat adalah kumpulan kata yang memiliki arti. Awali kalimat dengan huruf kapital dan akhiri dengan tanda titik, tanya, atau seru.\n\nContoh: Ibu memasak nasi. Siapa namamu? Aku suka membaca!\n\nAyo berlatih: buat dua kalimat tentang kegiatanmu di rumah."),
                    listOf("materi_mtk_01", "Penjumlahan dan Pengurangan", "Matematika",
                        "Penjumlahan berarti menggabungkan jumlah. Contoh: 12 + 5 = 17. Pengurangan berarti mengambil sebagian. Contoh: 17 - 5 = 12.\n\nGunakan benda di sekitarmu untuk membantu berhitung.\n\nAyo berlatih: hitung 23 + 4 dan 28 - 6."),
                    listOf("materi_pancasila_01", "Hidup Rukun dan Aturan", "Pendidikan Pancasila",
                        "Hidup rukun berarti saling menyayangi, menghormati, dan membantu. Di rumah dan sekolah kita perlu menaati aturan.\n\nContoh: mengantre, menjaga kebersihan, berkata sopan, dan berbagi dengan teman.\n\nAyo ceritakan satu sikap baik yang kamu lakukan hari ini."),
                    listOf("materi_seni_01", "Mengenal Warna dan Bentuk", "Seni dan Budaya",
                        "Warna primer adalah merah, kuning, dan biru. Bentuk sederhana antara lain lingkaran, segitiga, persegi, dan persegi panjang.\n\nKita dapat membuat gambar dari gabungan warna dan bentuk.\n\nAyo gambar rumah menggunakan bentuk persegi dan segitiga."),
                    listOf("materi_pjok_01", "Gerak Dasar dan Hidup Sehat", "PJOK",
                        "Gerak dasar meliputi berjalan, berlari, melompat, dan melempar. Sebelum olahraga, lakukan pemanasan. Setelah bermain, minum air dan istirahat.\n\nAyo bergerak: berjalan di tempat, lalu lakukan lima lompatan kecil dengan aman.")
                )
                val batch = db.batch()
                starterMaterials.forEach { item ->
                    batch.set(db.collection("materi").document(item[0]), mapOf(
                        "judul" to item[1], "mapel" to item[2], "semester" to "1",
                        "konten" to item[3], "jenis" to "materi_bawaan",
                        "createdAt" to FieldValue.serverTimestamp()
                    ))
                }
                batch.commit()
            }
        }
        db.collection("soal").get().addOnSuccessListener { existing ->
            // Dokumen kosong/placeholder tidak boleh menghalangi pembuatan soal bawaan.
            val hasUsableQuestions = existing.documents.any { !it.getString("pertanyaan").isNullOrBlank() }
            if (!hasUsableQuestions) {
                val starterQuestions = listOf(
                    listOf("latihan_bindo_01", "Bahasa Indonesia • Kalimat", "Bahasa Indonesia", "Huruf apa yang digunakan untuk mengawali kalimat?", "Huruf kapital", "Huruf kecil", "Angka", "Tanda koma", "A"),
                    listOf("latihan_bindo_02", "Bahasa Indonesia • Tanda Baca", "Bahasa Indonesia", "Tanda baca untuk mengakhiri kalimat tanya adalah ...", "Titik (.)", "Tanda tanya (?)", "Koma (,)", "Tanda seru (!)", "B"),
                    listOf("latihan_mtk_01", "Matematika • Penjumlahan", "Matematika", "Berapakah hasil 12 + 5?", "15", "16", "17", "18", "C"),
                    listOf("latihan_mtk_02", "Matematika • Pengurangan", "Matematika", "Berapakah hasil 20 - 7?", "11", "12", "13", "14", "C"),
                    listOf("latihan_pancasila_01", "Pancasila • Hidup Rukun", "Pendidikan Pancasila", "Sikap yang menunjukkan hidup rukun adalah ...", "Mengejek teman", "Berbagi dengan teman", "Berebut mainan", "Tidak mau membantu", "B"),
                    listOf("latihan_pancasila_02", "Pancasila • Aturan", "Pendidikan Pancasila", "Saat menunggu giliran, kita sebaiknya ...", "Menyerobot", "Mendorong teman", "Mengantre dengan tertib", "Berteriak", "C"),
                    listOf("latihan_seni_01", "Seni • Warna Primer", "Seni dan Budaya", "Manakah yang termasuk warna primer?", "Merah", "Merah muda", "Cokelat", "Abu-abu", "A"),
                    listOf("latihan_seni_02", "Seni • Bentuk", "Seni dan Budaya", "Bentuk yang memiliki tiga sisi adalah ...", "Lingkaran", "Persegi", "Segitiga", "Persegi panjang", "C"),
                    listOf("latihan_pjok_01", "PJOK • Pemanasan", "PJOK", "Apa yang sebaiknya dilakukan sebelum olahraga?", "Langsung berlari cepat", "Pemanasan", "Tidur", "Makan banyak", "B"),
                    listOf("latihan_pjok_02", "PJOK • Kebersihan", "PJOK", "Setelah bermain dan berkeringat, kita sebaiknya ...", "Tidak perlu membersihkan diri", "Memakai baju basah terus", "Membersihkan diri dan minum air", "Tidak beristirahat", "C")
                )
                val batch = db.batch()
                starterQuestions.forEach { q ->
                    val ref = db.collection("soal").document(q[0])
                    batch.set(ref, mapOf(
                        "judul" to q[1], "kelas" to "2", "mapel" to q[2], "pertanyaan" to q[3],
                        "pilihanA" to q[4], "pilihanB" to q[5], "pilihanC" to q[6], "pilihanD" to q[7],
                        "jenis" to "pilihan_ganda", "sumber" to "bawaan"
                    ))
                    batch.set(db.collection("kunci_soal").document(q[0]), mapOf("jawaban" to q[8]))
                }
                batch.commit()
            }
        }
        db.collection("pengumpulan").addSnapshotListener { snap, _ ->
            submissions = snap?.documents.orEmpty().map { doc ->
                doc.data.orEmpty() + ("_id" to doc.id)
            }
        }
        db.collection("materi").addSnapshotListener { snap, _ ->
            teacherMaterials = snap?.documents?.map { it.data.orEmpty() + ("_id" to it.id) } ?: emptyList()
        }
        db.collection("soal").addSnapshotListener { snap, _ ->
            val docs = snap?.documents.orEmpty()
            // Abaikan dokumen placeholder yang semua kolom soalnya masih kosong.
            teacherQuestions = docs.filter { !it.getString("pertanyaan").isNullOrBlank() }
                .map { it.data.orEmpty() + ("_id" to it.id) }
            val legacy = docs.filter { it.getString("kunciJawaban") != null }
            if (legacy.isNotEmpty()) {
                val batch = db.batch()
                legacy.forEach { doc ->
                    batch.set(db.collection("kunci_soal").document(doc.id), mapOf("jawaban" to doc.getString("kunciJawaban")))
                    batch.update(doc.reference, "kunciJawaban", FieldValue.delete())
                }
                batch.commit().addOnSuccessListener { status = "Migrasi kunci jawaban lama selesai. Kunci kini dipisahkan." }
                    .addOnFailureListener { status = "Migrasi kunci jawaban gagal: ${it.localizedMessage}" }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(state = dashboardListState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val dashboardStudentCount = submissions.mapNotNull { it["siswaUid"]?.toString() }.distinct().size
            val dashboardAverage = if (submissions.isEmpty()) 0 else submissions.map { (it["nilai"] as? Number)?.toInt() ?: 0 }.average().toInt()
            TeacherHeroCard(submissions.size, teacherMaterials.size, teacherQuestions.size, dashboardStudentCount, dashboardAverage)
        }
        item {
            SectionCard("✨ Menu utama guru") {
                Text("Pilih kegiatan yang ingin dilakukan.", color = Color.Gray, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    TeacherMenuTile("👩‍🎓", "Kelola\nSiswa", Color(0xFFDDF1FF), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(4) }
                    }
                    TeacherMenuTile("☁️", "Upload\nMateri", Color(0xFFDDF7E8), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(5) }
                    }
                    TeacherMenuTile("📝", "Buat\nTugas", Color(0xFFFFEFCF), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(6) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    TeacherMenuTile("📊", "Laporan", Color(0xFFEAE3FF), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(10) }
                    }
                    TeacherMenuTile("📚", "Daftar\nMateri", Color(0xFFFFE2E9), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(7) }
                    }
                    TeacherMenuTile("🧩", "Daftar\nSoal", Color(0xFFE1F5F5), Modifier.weight(1f)) {
                        dashboardScope.launch { dashboardListState.animateScrollToItem(8) }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF2FF)), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("✨ Ringkasan kelas", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    val studentCount = submissions.mapNotNull { it["siswaUid"]?.toString() }.distinct().size
                    val averageScore = if (submissions.isEmpty()) 0 else submissions.map { (it["nilai"] as? Number)?.toInt() ?: 0 }.average().toInt()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryTile("📚", teacherMaterials.size.toString(), "Materi", Modifier.weight(1f))
                        SummaryTile("🧩", teacherQuestions.size.toString(), "Tugas", Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryTile("👧", studentCount.toString(), "Siswa", Modifier.weight(1f))
                        SummaryTile("📊", "$averageScore%", "Nilai rata-rata", Modifier.weight(1f))
                    }
                    Text("Terima kasih sudah mendampingi anak-anak belajar hari ini! 🌈", color = Blue, fontSize = 12.sp)
                }
            }
        }
        item {
            val leaderboard = submissions
                .filter { it["statusPemeriksaan"]?.toString() == "diperiksa" || it["nilai"] is Number }
                .groupBy { it["siswaUid"]?.toString().orEmpty() }
                .filterKeys { it.isNotBlank() }
                .map { (studentUid, rows) ->
                    val scores = rows.mapNotNull { (it["nilai"] as? Number)?.toInt() }
                    val average = if (scores.isEmpty()) 0 else scores.average().toInt()
                    val stars = rows.sumOf { (it["bintang"] as? Number)?.toInt() ?: 0 }
                    val studentName = rows.firstNotNullOfOrNull { it["namaSiswa"]?.toString()?.takeIf(String::isNotBlank) } ?: "Siswa"
                    Triple(studentName, average, stars) to rows.size
                }
                .sortedWith(compareByDescending<Pair<Triple<String, Int, Int>, Int>> { it.first.second }
                    .thenByDescending { it.first.third })
                .take(10)
            SectionCard("🏆 Peringkat 10 siswa terbaik") {
                if (leaderboard.isEmpty()) {
                    Text("Peringkat akan muncul setelah guru memberi nilai.", color = Color.Gray, fontSize = 12.sp)
                } else {
                    leaderboard.forEachIndexed { index, entry ->
                        val (student, count) = entry
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(listOf("🥇", "🥈", "🥉").getOrElse(index) { "${index + 1}." },
                                color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Column(Modifier.weight(1f)) {
                                Text(student.first, color = Navy, fontWeight = FontWeight.Bold)
                                Text("$count tugas dinilai • ⭐ ${student.third}", color = Color.Gray, fontSize = 11.sp)
                            }
                            Text("${student.second}%", color = Blue, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        }
                        if (index != leaderboard.lastIndex) Divider(color = Page)
                    }
                }
            }
        }
        item {
            val subjectByQuestion = teacherQuestions.associate {
                it["_id"]?.toString().orEmpty() to it["mapel"]?.toString().orEmpty()
            }
            SectionCard("📊 Capaian per mata pelajaran") {
                subjects.forEach { subjectName ->
                    val subjectRows = submissions.filter {
                        subjectByQuestion[it["soalId"]?.toString().orEmpty()] == subjectName
                    }
                    val average = if (subjectRows.isEmpty()) 0 else
                        subjectRows.map { (it["nilai"] as? Number)?.toInt() ?: 0 }.average().toInt()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(subjectName, color = Navy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${subjectRows.size} jawaban • rata-rata $average", color = Color.Gray, fontSize = 11.sp)
                        }
                        Text("⭐ ${subjectRows.sumOf { (it["bintang"] as? Number)?.toInt() ?: 0 }}",
                            color = Blue, fontWeight = FontWeight.Bold)
                    }
                    if (subjectName != subjects.last()) Divider(color = Page)
                }
            }
        }
        item {
            SectionCard("Buat akun siswa") {
                OutlinedTextField(id, { id = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) }, label = { Text("User ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(name, { name = it }, label = { Text("Nama siswa") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN 4–8 angka") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                Button(onClick = {
                    if (id.length < 3 || name.isBlank() || pin.length !in 4..8) status = "Lengkapi User ID, nama, dan PIN 4–8 angka."
                    else onCreateStudent(id, name, pin) { ok, msg ->
                        status = msg
                        if (ok) { id = ""; name = ""; pin = "" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Buat akun siswa") }
            }
        }
        item {
            SectionCard("Unggah materi pelajaran") {
                OutlinedTextField(title, { title = it }, label = { Text("Judul materi") }, modifier = Modifier.fillMaxWidth())
                SubjectPicker(subject) { subject = it }
                OutlinedTextField(semester, { semester = it }, label = { Text("Semester") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                var pickedUri by remember { mutableStateOf<Uri?>(null) }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri = it }
                OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "image/*", "text/plain")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (pickedUri == null) "Pilih file materi (Word / PDF / gambar)" else "File terpilih: ${pickedUri?.lastPathSegment}")
                }
                if (editMaterialId != null) {
                    OutlinedButton(onClick = {
                        db.collection("materi").document(editMaterialId!!).update(
                            mapOf("judul" to title.trim(), "mapel" to subject, "semester" to semester)
                        ).addOnSuccessListener {
                            status = "Materi berhasil diperbarui."
                            editMaterialId = null
                            title = ""
                        }.addOnFailureListener { status = "Gagal memperbarui materi: ${it.localizedMessage}" }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Simpan perubahan materi") }
                }
                Button(onClick = {
                    val uri = pickedUri
                    if (title.isBlank() || uri == null) status = "Isi judul dan pilih file materi."
                    else {
                        val docId = UUID.randomUUID().toString()
                        val ref = FirebaseStorage.getInstance().reference.child("materi/$docId")
                        ref.putFile(uri).continueWithTask { task ->
                            if (!task.isSuccessful) throw task.exception ?: Exception("Upload gagal")
                            ref.downloadUrl
                        }.addOnSuccessListener { url ->
                            db.collection("materi").document(docId).set(
                                mapOf("judul" to title.trim(), "kelas" to "2", "mapel" to subject,
                                    "semester" to semester, "fileUrl" to url.toString(),
                                    "fileName" to (uri.lastPathSegment ?: "materi"),
                                    "mimeType" to (context.contentResolver.getType(uri) ?: "application/octet-stream"),
                                    "createdAt" to FieldValue.serverTimestamp())
                            ).addOnSuccessListener { status = "Materi berhasil diunggah."; title = ""; pickedUri = null }
                                .addOnFailureListener { status = "Gagal menyimpan materi: ${it.localizedMessage}" }
                        }.addOnFailureListener { status = "Upload gagal: ${it.localizedMessage}" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Unggah materi") }
            }
        }
        item {
            SectionCard("Buat soal pilihan ganda") {
                OutlinedTextField(questionTitle, { questionTitle = it }, label = { Text("Judul tugas") }, modifier = Modifier.fillMaxWidth())
                SubjectPicker(subject) { subject = it }
                OutlinedTextField(question, { question = it }, label = { Text("Pertanyaan") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(optionA, { optionA = it }, label = { Text("Pilihan A") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(optionB, { optionB = it }, label = { Text("Pilihan B") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(optionC, { optionC = it }, label = { Text("Pilihan C") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(optionD, { optionD = it }, label = { Text("Pilihan D") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(answer, { answer = it.uppercase().take(1) }, label = { Text("Kunci jawaban (A/B/C/D)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = {
                    if (questionTitle.isBlank() || question.isBlank() || listOf(optionA, optionB, optionC, optionD).any { it.isBlank() } || answer !in listOf("A", "B", "C", "D")) status = "Lengkapi soal dan kunci jawaban."
                    else {
                        val data = mapOf("judul" to questionTitle, "kelas" to "2", "mapel" to subject,
                            "pertanyaan" to question, "pilihanA" to optionA, "pilihanB" to optionB,
                            "pilihanC" to optionC, "pilihanD" to optionD)
                        val existingId = editQuestionId
                        val questionRef = if (existingId == null) db.collection("soal").document() else db.collection("soal").document(existingId)
                        val batch = db.batch()
                        batch.set(questionRef, data, com.google.firebase.firestore.SetOptions.merge())
                        batch.set(db.collection("kunci_soal").document(questionRef.id), mapOf("jawaban" to answer))
                        batch.commit().addOnSuccessListener { status = if (existingId == null) "Soal berhasil diterbitkan." else "Soal berhasil diperbarui."; editQuestionId = null; questionTitle = ""; question = ""; optionA = ""; optionB = ""; optionC = ""; optionD = ""; answer = "" }
                            .addOnFailureListener { status = "Gagal menyimpan soal: ${it.localizedMessage}" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (editQuestionId == null) "Terbitkan soal" else "Simpan perubahan soal") }
            }
        }
        item {
            SectionCard("Kelola materi") {
                if (teacherMaterials.isEmpty()) Text("Belum ada materi.", color = Color.Gray)
                teacherMaterials.forEach { material ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(material["judul"]?.toString() ?: "Materi", color = Navy, fontWeight = FontWeight.SemiBold)
                            Text(material["mapel"]?.toString() ?: "", color = Color.Gray, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            editMaterialId = material["_id"]?.toString()
                            title = material["judul"]?.toString().orEmpty()
                            subject = material["mapel"]?.toString() ?: subjects.first()
                            semester = material["semester"]?.toString() ?: "1"
                            status = "Materi dimuat ke formulir. Ubah data lalu simpan perubahan."
                        }) { Text("Edit") }
                        TextButton(onClick = {
                            val mid = material["_id"]?.toString() ?: return@TextButton
                            db.collection("materi").document(mid).delete().addOnSuccessListener { status = "Materi berhasil dihapus." }
                                .addOnFailureListener { status = "Gagal menghapus materi: ${it.localizedMessage}" }
                        }) { Text("Hapus", color = Color(0xFFB3261E)) }
                    }
                    Divider(color = Page)
                }
            }
        }
        item {
            SectionCard("Kelola soal") {
                if (teacherQuestions.isEmpty()) Text("Belum ada soal.", color = Color.Gray)
                teacherQuestions.forEach { q ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(q["judul"]?.toString() ?: "Soal", color = Navy, fontWeight = FontWeight.SemiBold)
                            Text(q["mapel"]?.toString() ?: "", color = Color.Gray, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            editQuestionId = q["_id"]?.toString()
                            questionTitle = q["judul"]?.toString().orEmpty()
                            question = q["pertanyaan"]?.toString().orEmpty()
                            optionA = q["pilihanA"]?.toString().orEmpty()
                            optionB = q["pilihanB"]?.toString().orEmpty()
                            optionC = q["pilihanC"]?.toString().orEmpty()
                            optionD = q["pilihanD"]?.toString().orEmpty()
                            answer = ""
                            db.collection("kunci_soal").document(q["_id"]?.toString().orEmpty()).get()
                                .addOnSuccessListener { keyDoc -> answer = keyDoc.getString("jawaban").orEmpty() }
                                .addOnFailureListener { status = "Kunci jawaban tidak dapat dimuat: ${it.localizedMessage}" }
                            subject = q["mapel"]?.toString() ?: subjects.first()
                            status = "Soal dimuat. Tunggu kunci jawaban terisi, lalu edit dan simpan."
                        }) { Text("Muat/Edit") }
                        TextButton(onClick = {
                            val qid = q["_id"]?.toString() ?: return@TextButton
                            val batch = db.batch()
                            batch.delete(db.collection("soal").document(qid))
                            batch.delete(db.collection("kunci_soal").document(qid))
                            batch.commit().addOnSuccessListener { status = "Soal dan kunci jawaban berhasil dihapus." }
                                .addOnFailureListener { status = "Gagal menghapus soal: ${it.localizedMessage}" }
                        }) { Text("Hapus", color = Color(0xFFB3261E)) }
                    }
                    Divider(color = Page)
                }
            }
        }
        item {
            val ranking = submissions.groupBy { it["namaSiswa"]?.toString() ?: "Siswa" }
                .map { (student, rows) -> Triple(student, rows.size, rows.sumOf { (it["nilai"] as? Number)?.toInt() ?: 0 }) }
                .sortedByDescending { it.third }.take(5)
            SectionCard("🏆 Peringkat kelas") {
                if (ranking.isEmpty()) Text("Peringkat akan muncul setelah siswa mengirim tugas.", color = Color.Gray)
                ranking.forEachIndexed { index, row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${index + 1}. ${row.first}", color = Navy, fontWeight = FontWeight.SemiBold)
                        Text("${row.second} tugas • ${row.third} poin", color = Blue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { reportLauncher.launch("Laporan_Hasil_Belajar_Cinta_Ilmu.pdf") }, modifier = Modifier.fillMaxWidth()) {
                Text("📄 Cetak / Simpan Laporan PDF")
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Jawaban siswa (${submissions.size})", color = Navy, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("Semua") + subjects).forEach { filter ->
                        FilterChip(selected = selectedSubmissionSubject == filter,
                            onClick = { selectedSubmissionSubject = filter }, label = { Text(filter) })
                    }
                }
            }
        }
        val questionSubjects = teacherQuestions.associate {
            it["_id"]?.toString().orEmpty() to it["mapel"]?.toString().orEmpty()
        }
        val visibleSubmissions = submissions.filter {
            selectedSubmissionSubject == "Semua" ||
                questionSubjects[it["soalId"]?.toString().orEmpty()] == selectedSubmissionSubject
        }
        if (visibleSubmissions.isEmpty()) item {
            Text(if (submissions.isEmpty()) "Belum ada jawaban yang dikumpulkan."
                else "Belum ada jawaban untuk mata pelajaran ini.", color = Color.Gray)
        }
        items(visibleSubmissions) { item ->
            var scoreText by remember(item["_id"]) {
                mutableStateOf((item["nilai"] as? Number)?.toInt()?.toString() ?: "")
            }
            var noteText by remember(item["_id"]) {
                mutableStateOf(item["catatanGuru"]?.toString().orEmpty())
            }
            var showDeleteConfirm by remember(item["_id"]) { mutableStateOf(false) }
            val alreadyChecked = item["statusPemeriksaan"]?.toString() == "diperiksa"
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("👧  ${item["namaSiswa"]?.toString() ?: "Siswa"}", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Text("📚  ${item["judulSoal"]?.toString() ?: "Tugas"}", color = Navy)
                    Text("Jawaban siswa: ${item["jawaban"] ?: "-"}", color = Navy)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Nilai: ${item["nilai"] ?: "Belum diperiksa"}", color = Blue, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(12.dp))
                        Text("⭐ ${item["bintang"] ?: 0}", color = Navy, fontWeight = FontWeight.Bold)
                    }
                    if (alreadyChecked) {
                        Text("✅ Sudah diperiksa guru — nilai tetap dapat diedit", color = Color(0xFF16845B), fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("📝 Periksa jawaban dan berikan nilai", color = Navy, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = scoreText,
                        onValueChange = { scoreText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Nilai siswa (0–100)") },
                        supportingText = { Text("Masukkan nilai hasil pemeriksaan guru.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(500) },
                        label = { Text("Catatan guru (opsional)") },
                        supportingText = { Text("Catatan ini dapat dibaca siswa.") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val score = scoreText.toIntOrNull()
                            val submissionId = item["_id"]?.toString().orEmpty()
                            if (score == null || score !in 0..100) {
                                status = "Nilai harus berupa angka 0 sampai 100."
                            } else if (submissionId.isBlank()) {
                                status = "ID pengumpulan tidak ditemukan."
                            } else {
                                val stars = when {
                                    score >= 90 -> 5
                                    score >= 80 -> 4
                                    score >= 70 -> 3
                                    score >= 60 -> 2
                                    score > 0 -> 1
                                    else -> 0
                                }
                                db.collection("pengumpulan").document(submissionId).update(
                                    mapOf(
                                        "nilai" to score,
                                        "bintang" to stars,
                                        "catatanGuru" to noteText.trim(),
                                        "statusPemeriksaan" to "diperiksa",
                                        "diperiksaAt" to FieldValue.serverTimestamp(),
                                        "diperiksaOleh" to (FirebaseAuth.getInstance().currentUser?.uid ?: "")
                                    )
                                ).addOnSuccessListener {
                                    status = "Nilai dan catatan ${item["namaSiswa"] ?: "siswa"} berhasil disimpan. ⭐"
                                }.addOnFailureListener { error ->
                                    status = "Gagal menyimpan pemeriksaan: ${error.localizedMessage}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (alreadyChecked) "Simpan Perubahan Nilai & Catatan" else "✅ Simpan Pemeriksaan")
                    }
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFB3261E))
                    ) { Text("🗑️ Hapus jawaban siswa") }
                    if (showDeleteConfirm) {
                        AlertDialog(
                            onDismissRequest = { showDeleteConfirm = false },
                            title = { Text("Hapus jawaban siswa?") },
                            text = { Text("Jawaban, nilai, dan catatan ini akan dihapus permanen. Siswa dapat mengerjakan kembali jika tugas masih tersedia.") },
                            confirmButton = {
                                TextButton(onClick = {
                                    val submissionId = item["_id"]?.toString().orEmpty()
                                    db.collection("pengumpulan").document(submissionId).delete()
                                        .addOnSuccessListener { status = "Jawaban siswa berhasil dihapus." }
                                        .addOnFailureListener { status = "Gagal menghapus jawaban: ${it.localizedMessage}" }
                                    showDeleteConfirm = false
                                }) { Text("Ya, hapus", color = Color(0xFFB3261E)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteConfirm = false }) { Text("Batal") }
                            }
                        )
                    }
                }
            }
        }
        item { OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Keluar") } }
    }
    LaunchedEffect(status) {
        if (status.isNotBlank()) {
            delay(4000)
            status = ""
        }
    }
    if (status.isNotBlank()) {
        val isError = status.contains("gagal", ignoreCase = true) ||
            status.contains("tidak dapat", ignoreCase = true) ||
            status.contains("harus", ignoreCase = true) ||
            status.contains("tidak ditemukan", ignoreCase = true)
        Surface(
            modifier = Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clickable { status = "" },
            shape = RoundedCornerShape(18.dp),
            color = if (isError) Color(0xFFFFE7E7) else Color(0xFFE4F8EC),
            shadowElevation = 10.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (isError) "⚠️" else "✅", fontSize = 22.sp)
                Text(
                    status,
                    color = if (isError) Color(0xFF9B2525) else Color(0xFF176B43),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                Text("✕", color = if (isError) Color(0xFF9B2525) else Color(0xFF176B43))
            }
        }
    }
    }
}

@Composable
private fun TeacherHeroCard(submissions: Int, materials: Int, tasks: Int, students: Int, average: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0878F9)),
        shape = RoundedCornerShape(30.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(50), color = Color.White) {
                    Text("👨🏻‍🏫", modifier = Modifier.padding(10.dp), fontSize = 34.sp)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Bapak/Ibu Guru", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Guru Kelas 2 SD", color = Color(0xFFE8F3FF), fontSize = 12.sp)
                    Text("Selamat datang kembali! 👋", color = Color(0xFFE8F3FF), fontSize = 11.sp)
                }
                Surface(color = Color(0xFFFFD95A), shape = RoundedCornerShape(15.dp)) {
                    Text("⚙️", modifier = Modifier.padding(9.dp), fontSize = 20.sp)
                }
            }
            Surface(color = Color(0xFFEAF4FF), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("📊 Dashboard Guru", color = Navy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        TeacherMiniStat("📘", materials.toString(), "Materi", Modifier.weight(1f), Color(0xFFDCEEFF))
                        TeacherMiniStat("✅", tasks.toString(), "Tugas", Modifier.weight(1f), Color(0xFFDDF6E8))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        TeacherMiniStat("👩‍🎓", students.toString(), "Siswa", Modifier.weight(1f), Color(0xFFEAE3FF))
                        TeacherMiniStat("📊", "$average%", "Nilai", Modifier.weight(1f), Color(0xFFFFEFCF))
                    }
                }
            }
            Surface(color = Color(0xFF075FC7), shape = RoundedCornerShape(16.dp)) {
                Text(
                    "✨ Pantau tugas  •  Periksa hasil  •  Dampingi belajar",
                    modifier = Modifier.fillMaxWidth().padding(11.dp),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun TeacherMenuTile(icon: String, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier = modifier.clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = tint),
        shape = RoundedCornerShape(17.dp), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(vertical = 13.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(icon, fontSize = 31.sp)
            Text(label, color = Navy, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun TeacherMiniStat(icon: String, value: String, label: String, modifier: Modifier = Modifier, tint: Color = Color(0xFFEAF4FF)) {
    Surface(modifier = modifier, color = tint, shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(icon, fontSize = 22.sp)
            Text(value, color = Navy, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = Navy, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SummaryTile(emoji: String, value: String, label: String, modifier: Modifier = Modifier) {
    val tileColor = when (label) {
        "Materi" -> Color(0xFFDCEEFF)
        "Tugas" -> Color(0xFFDDF6E8)
        "Siswa" -> Color(0xFFEAE3FF)
        else -> Color(0xFFFFEFCF)
    }
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = tileColor), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(emoji, fontSize = 23.sp)
            Text(value, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
            Text(label, color = Navy, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StudentScreen(db: FirebaseFirestore, storage: FirebaseStorage, functions: FirebaseFunctions, studentName: String, uid: String, onLogout: () -> Unit) {
    val context = LocalContext.current
    var materials by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var questions by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var selectedAnswers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var status by remember { mutableStateOf("") }
    var earnedStars by remember { mutableIntStateOf(0) }
    var completedTasks by remember { mutableIntStateOf(0) }
    var submissionHistory by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var selectedSubject by remember { mutableStateOf("Semua") }
    var studentTab by remember { mutableStateOf("Beranda") }
    val subjectFilters = listOf("Semua") + subjects
    val visibleMaterials = remember(materials, selectedSubject) { materials.filter { selectedSubject == "Semua" || it["mapel"]?.toString() == selectedSubject } }
    val visibleQuestions = remember(questions, selectedSubject) { questions.filter { selectedSubject == "Semua" || it["mapel"]?.toString() == selectedSubject } }
    val completedQuestionIds = remember(submissionHistory) {
        submissionHistory.mapNotNull { it["soalId"]?.toString() }.toSet()
    }

    LaunchedEffect(status) {
        if (status.isNotBlank()) {
            delay(4500)
            status = ""
        }
    }

    LaunchedEffect(uid) {
        db.collection("pengumpulan").whereEqualTo("siswaUid", uid).addSnapshotListener { snap, _ ->
            val rows = snap?.documents.orEmpty()
            completedTasks = rows.size
            earnedStars = rows.sumOf { (it.getLong("bintang") ?: 0L).toInt() }
            submissionHistory = rows.sortedByDescending { it.getTimestamp("submittedAt")?.seconds ?: 0L }.map { it.data.orEmpty() }
        }
        db.collection("materi").addSnapshotListener { snap, _ ->
            materials = snap?.documents?.map { it.data.orEmpty() + ("_id" to it.id) } ?: emptyList()
        }
        db.collection("soal").addSnapshotListener { snap, _ ->
            questions = snap?.documents.orEmpty()
                .filter { !it.getString("pertanyaan").isNullOrBlank() }
                .map { it.data.orEmpty() + ("_id" to it.id) }
        }
    }

    Column(Modifier.fillMaxSize()) {
      Box(Modifier.weight(1f)) {
       if (studentTab == "Beranda") {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { StudentWelcomeCard(studentName, earnedStars, completedTasks) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F4FF)), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🚀", fontSize = 25.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("Misi Hari Ini", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    }
                    Text("Selesaikan latihan dan kumpulkan bintang ya!", color = Navy, fontSize = 13.sp)
                    LinearProgressIndicator(progress = { (completedTasks.coerceAtMost(10) / 10f) }, modifier = Modifier.fillMaxWidth().height(10.dp), color = Color(0xFF20C65A), trackColor = Color.White)
                    Text("$completedTasks dari 10 tugas selesai", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("📚 Mata pelajaranku", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                    TextButton(onClick = { selectedSubject = "Semua" }) {
                        Text("Lihat semua", color = Blue, fontSize = 11.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    subjects.forEach { mapel ->
                        SubjectTile(mapel, selectedSubject == mapel, Modifier.width(112.dp).heightIn(min = 112.dp)) {
                            selectedSubject = if (selectedSubject == mapel) "Semua" else mapel
                        }
                    }
                }
                if (selectedSubject != "Semua") {
                    Surface(color = Color(0xFFEAF3FF), shape = RoundedCornerShape(50)) {
                        Text("Sedang dipilih: $selectedSubject",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Sunshine), shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("⭐ $earnedStars", color = Navy, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Bintang terkumpul", color = Navy, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("📝 $completedTasks", color = Navy, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Tugas dikirim", color = Navy, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            SectionCard("🏅 Lencana Pencapaian") {
                val badges = listOf("🌱 Pemula Hebat" to 0, "📘 Rajin Belajar" to 6, "🏅 Bintang Kelas" to 15, "🏆 Juara Ilmu" to 30)
                badges.forEach { badge ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${badge.first} • ${badge.second} bintang", color = Navy, fontWeight = FontWeight.SemiBold)
                        Text(if (earnedStars >= badge.second) "Terbuka ✓" else "🔒", color = if (earnedStars >= badge.second) Color(0xFF16845B) else Color.Gray)
                    }
                }
            }
        }
        item { Text("📚 Materi Petualangan", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp) }
        if (visibleMaterials.isEmpty()) item { Text(if (materials.isEmpty()) "Belum ada materi. Tunggu guru mengunggah materi." else "Belum ada materi untuk mapel ini. Coba pilih mapel lain ya! 😊", color = Color.Gray) }
        items(visibleMaterials) { material ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("📘  "+(material["judul"]?.toString() ?: "Materi"), color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text("${material["mapel"] ?: ""} • Semester ${material["semester"] ?: ""}", color = Color.Gray, fontSize = 12.sp)
                    val content = material["konten"]?.toString().orEmpty()
                    if (content.isNotBlank()) Text(content, color = Navy, fontSize = 13.sp)
                    val url = material["fileUrl"]?.toString().orEmpty()
                    if (url.isNotBlank()) TextButton(onClick = {
                        val mimeType = material["mimeType"]?.toString() ?: when {
                            url.contains(".docx", ignoreCase = true) -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            url.contains(".doc", ignoreCase = true) -> "application/msword"
                            else -> "application/pdf"
                        }
                        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), mimeType)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { context.startActivity(intent) } catch (_: Exception) { status = "Tidak dapat membuka file." }
                    }) { Text("📖  Buka dan Pelajari") }
                    else if (content.isBlank()) Text("Materi belum memiliki isi atau file.", color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
        item { Text("🧩 Tantangan & Latihan", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp) }
        if (visibleQuestions.isEmpty()) item { Text(if (questions.isEmpty()) "Belum ada tugas dari guru." else "Belum ada tantangan untuk mapel ini. Yuk pilih yang lain! 🌟", color = Color.Gray) }
        items(visibleQuestions) { q ->
            val qid = q["_id"]?.toString() ?: return@items
            val isCompleted = qid in completedQuestionIds
            val selected = selectedAnswers[qid]
            val options = listOf("A", "B", "C", "D")
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(25.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0878F9)),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🧩", fontSize = 25.sp)
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text("MISI LATIHAN", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(q["judul"]?.toString() ?: "Tantangan Seru", color = Color.White,
                                    fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Surface(color = Color(0xFFFFD95A), shape = RoundedCornerShape(50)) {
                                Text(if (isCompleted) "✓ Selesai" else "Ayo!", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                            }
                        }
                    }
                    Text(q["mapel"]?.toString() ?: "", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(q["pertanyaan"]?.toString() ?: "", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                    Text("Pilih satu jawaban yang paling tepat:", color = Color.Gray, fontSize = 12.sp)
                    options.forEach { key ->
                        val value = q["pilihan$key"]?.toString().orEmpty()
                        if (value.isNotBlank()) {
                            val chosen = selected == key
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !isCompleted) {
                                    selectedAnswers = selectedAnswers + (qid to key)
                                },
                                colors = CardDefaults.cardColors(
                                    containerColor = when {
                                        isCompleted -> Color(0xFFF0F5FA)
                                        chosen -> Color(0xFFDCEBFF)
                                        else -> Color(0xFFF8FAFF)
                                    }
                                ),
                                shape = RoundedCornerShape(17.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    if (chosen) 2.dp else 1.dp,
                                    if (chosen) Blue else Color(0xFFDCE4F0)
                                )
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        color = if (chosen) Blue else Color(0xFFE3EDFA),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(key, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                            color = if (chosen) Color.White else Navy, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Text(value, color = Navy, fontSize = 15.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.weight(1f))
                                    if (chosen) Text("✓", color = Blue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                                }
                            }
                        }
                    }
                    if (isCompleted) {
                        Surface(color = Color(0xFFE4F8EC), shape = RoundedCornerShape(15.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("🎉 Tugas berhasil dikumpulkan!", color = Color(0xFF16845B), fontWeight = FontWeight.ExtraBold)
                                Text(
                                    if (submissionHistory.firstOrNull { it["soalId"]?.toString() == qid }?.get("statusPemeriksaan")?.toString() == "diperiksa")
                                        "Nilaimu sudah diperiksa guru. Lihat hasil di menu Nilai."
                                    else "Hebat! Guru akan memeriksa jawabanmu.",
                                    color = Color(0xFF176B43), fontSize = 12.sp
                                )
                            }
                        }
                    }
                    Button(
                        enabled = !isCompleted,
                        onClick = {
                            if (selected == null) status = "Pilih jawaban terlebih dahulu."
                            else {
                                // Firebase Spark: kirim jawaban untuk dinilai guru.
                                // Kunci jawaban tetap privat; tidak ada nilai yang dihitung di perangkat siswa.
                                val questionRef = db.collection("soal").document(qid)
                                val submissionRef = db.collection("pengumpulan").document("${qid}_${uid}")
                                db.runTransaction { transaction ->
                                    val questionSnap = transaction.get(questionRef)
                                    if (!questionSnap.exists()) throw IllegalStateException("Soal tidak ditemukan.")
                                    val profileRef = db.collection("users").document(uid)
                                    val profileSnap = transaction.get(profileRef)
                                    val payload = hashMapOf<String, Any>(
                                        "soalId" to qid,
                                        "judulSoal" to (questionSnap.getString("judul") ?: "Tugas"),
                                        "namaSiswa" to (profileSnap.getString("nama") ?: studentName),
                                        "siswaUid" to uid,
                                        "jawaban" to selected,
                                        "statusPemeriksaan" to "menunggu_penilaian",
                                        "submittedAt" to FieldValue.serverTimestamp()
                                    )
                                    transaction.set(submissionRef, payload)
                                }.addOnSuccessListener {
                                    status = "Jawaban berhasil dikirim! Guru akan memeriksa dan memberikan nilai. 🌟"
                                }.addOnFailureListener { error ->
                                    status = "Gagal mengirim jawaban: ${error.localizedMessage ?: "Periksa koneksi atau apakah tugas sudah pernah dikumpulkan."}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(53.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(if (isCompleted) "✅ Sudah Dikumpulkan" else "🎯  Kirim Jawaban", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        item { OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Keluar") } }
    }
       } else {
          StudentBottomPage(studentTab, studentName, earnedStars, completedTasks, submissionHistory, onLogout)
       }
       if (status.isNotBlank()) {
           val isError = status.contains("gagal", ignoreCase = true) ||
               status.contains("belum", ignoreCase = true) ||
               status.contains("tidak", ignoreCase = true) ||
               status.contains("pilih", ignoreCase = true) ||
               status.contains("periksa", ignoreCase = true)
           Surface(
               modifier = Modifier.align(Alignment.TopCenter)
                   .fillMaxWidth()
                   .padding(horizontal = 14.dp, vertical = 10.dp)
                   .clickable { status = "" },
               shape = RoundedCornerShape(18.dp),
               color = if (isError) Color(0xFFFFE7E7) else Color(0xFFE4F8EC),
               shadowElevation = 12.dp
           ) {
               Row(
                   Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                   verticalAlignment = Alignment.CenterVertically,
                   horizontalArrangement = Arrangement.spacedBy(10.dp)
               ) {
                   Text(if (isError) "⚠️" else "🎉", fontSize = 22.sp)
                   Text(
                       status,
                       color = if (isError) Color(0xFF9B2525) else Color(0xFF176B43),
                       fontWeight = FontWeight.SemiBold,
                       fontSize = 14.sp,
                       modifier = Modifier.weight(1f)
                   )
                   Text("✕", color = if (isError) Color(0xFF9B2525) else Color(0xFF176B43))
               }
           }
       }
      }
      Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 8.dp, vertical = 7.dp),
          horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
          listOf("Beranda", "Nilai", "Lencana", "Profil").forEach { tab ->
              val chosen = studentTab == tab
              TextButton(onClick = { studentTab = tab }, modifier = Modifier.weight(1f)) {
                  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(when(tab) { "Beranda" -> "🏠"; "Nilai" -> "📋"; "Lencana" -> "🏅"; else -> "👤" }, fontSize = 19.sp)
                      Text(tab, color = if (chosen) Blue else Color.Gray, fontSize = 10.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
                  }
              }
          }
      }
    }
}

@Composable
private fun StudentBottomPage(tab: String, name: String, stars: Int, completed: Int, history: List<Map<String, Any>>, onLogout: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeaderCard(when(tab) { "Nilai" -> "Nilai Belajarku"; "Lencana" -> "Koleksi Lencana"; else -> "Profil Siswa" }, "Terus semangat belajar setiap hari! 🌈") }
        when(tab) {
            "Nilai" -> {
                item { SectionCard("📊 Ringkasan hasil belajar") {
                    Text("Tugas dikumpulkan: $completed", color = Navy, fontWeight = FontWeight.Bold)
                    Text("Bintang diperoleh: ⭐ $stars", color = Blue, fontWeight = FontWeight.Bold)
                } }
                if(history.isEmpty()) item { Text("Belum ada nilai. Yuk kerjakan latihan pertamamu!", color = Color.Gray) }
                items(history) { row ->
                    SectionCard("📝 " + (row["judulSoal"]?.toString() ?: "Tugas")) {
                        Text("Jawaban: ${row["jawaban"] ?: "-"}", color = Navy)
                        Text("Nilai: ${row["nilai"] ?: "Belum tersedia"}", color = Blue, fontWeight = FontWeight.Bold)
                        Text("Bintang: ⭐ ${row["bintang"] ?: 0}", color = Navy)
                        val teacherNote = row["catatanGuru"]?.toString().orEmpty()
                        if (teacherNote.isNotBlank()) {
                            Text("💬 Catatan guru: $teacherNote", color = Color(0xFF16845B), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            "Lencana" -> {
                item { SectionCard("🏆 Prestasimu") {
                    Text("Kamu sudah mengumpulkan $stars bintang. Hebat!", color = Navy)
                    listOf("🌱 Pemula Hebat" to 0, "📘 Rajin Belajar" to 6, "🏅 Bintang Kelas" to 15, "🏆 Juara Ilmu" to 30).forEach { badge ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${badge.first} • ${badge.second} bintang", color = Navy)
                            Text(if(stars >= badge.second) "Terbuka ✓" else "🔒", color = Blue)
                        }
                    }
                } }
            }
            else -> {
                item { SectionCard("👧 Profil Belajar") {
                    Text("Nama: $name", color = Navy, fontWeight = FontWeight.Bold)
                    Text("Kelas: 2 SD", color = Navy)
                    Text("Tugas selesai: $completed", color = Navy)
                    Text("Bintang: ⭐ $stars", color = Navy)
                } }
                item { Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Keluar dari akun") } }
            }
        }
    }
}
@Composable
private fun StudentWelcomeCard(name: String, stars: Int, completed: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0878F9)),
        shape = RoundedCornerShape(30.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("🌈 CINTA ILMU", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Halo, $name! 👋", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Siap jadi anak hebat hari ini?", color = Color(0xFFEAF4FF), fontSize = 13.sp)
                    Surface(color = Color(0xFFFFD95A), shape = RoundedCornerShape(50)) {
                        Text("KELAS 2 SD", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            color = Color(0xFF17345B), fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("👧🏻", fontSize = 54.sp)
                    Surface(color = Color(0xFFFFF1BD), shape = RoundedCornerShape(18.dp)) {
                        Text("⭐ $stars", modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                }
            }
            Surface(color = Color(0xFFEAF4FF), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("🚀 Progres Belajar", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        Text("${(completed.coerceAtMost(10) * 10)}%", color = Blue, fontWeight = FontWeight.ExtraBold)
                    }
                    LinearProgressIndicator(
                        progress = { completed.coerceAtMost(10) / 10f },
                        modifier = Modifier.fillMaxWidth().height(12.dp),
                        color = Color(0xFF20C65A), trackColor = Color.White
                    )
                    Text("$completed dari 10 tugas selesai • Terus semangat! ✨",
                        color = Navy, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            Surface(color = Color(0xFF075FC7), shape = RoundedCornerShape(18.dp)) {
                Text("✨ Belajar • Bermain • Raih Prestasi • Kamu Pasti Bisa! ✨",
                    modifier = Modifier.fillMaxWidth().padding(11.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SubjectTile(name: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val icon = when (name) {
        "Bahasa Indonesia" -> "📖"
        "Matematika" -> "🔢"
        "Pendidikan Pancasila" -> "🇮🇩"
        "Seni dan Budaya" -> "🎨"
        else -> "⚽"
    }
    val tileColor = when (name) {
        "Bahasa Indonesia" -> Color(0xFFFFE1E8)
        "Matematika" -> Color(0xFFFFF0C2)
        "Pendidikan Pancasila" -> Color(0xFFE7E4FF)
        "Seni dan Budaya" -> Color(0xFFDDF5FF)
        else -> Color(0xFFE0F5E6)
    }
    Card(modifier = modifier.clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = tileColor), shape = RoundedCornerShape(22.dp), border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, Blue) else null, elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 5.dp else 2.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 7.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(icon, fontSize = 32.sp)
            Text(name, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, minLines = 2, lineHeight = 13.sp)
            if (selected) Text("Dipilih ✓", color = Blue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SubjectPicker(value: String, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Mata pelajaran: $value") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            subjects.forEach { subject -> DropdownMenuItem(text = { Text(subject) }, onClick = { onChange(subject); expanded = false }) }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = Navy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun HeaderCard(title: String, subtitle: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1479E8)), shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("📚", fontSize = 22.sp)
                Text("CINTA ILMU", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text("🌈", fontSize = 25.sp)
            }
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Color(0xFFEAF4FF), fontSize = 15.sp)
            Text("⭐ Terus berusaha, kamu pasti bisa! ⭐", color = Color(0xFFFFF1BD),
                fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun createLearningReport(
    context: android.content.Context,
    uri: Uri,
    rows: List<Map<String, Any>>,
    questions: List<Map<String, Any>>
) {
    val pdf = PdfDocument()
    val paint = Paint().apply { textSize = 10.5f; isAntiAlias = true; color = android.graphics.Color.rgb(35, 55, 80) }
    val headingPaint = Paint().apply { textSize = 15f; isAntiAlias = true; isFakeBoldText = true; color = android.graphics.Color.rgb(24, 52, 91) }
    val sectionPaint = Paint().apply { textSize = 12f; isAntiAlias = true; isFakeBoldText = true; color = android.graphics.Color.rgb(52, 120, 229) }
    var pageNumber = 1
    var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
    var y = 48f
    fun nextPage() {
        pdf.finishPage(page)
        pageNumber++
        page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        y = 48f
    }
    fun writeLine(value: String, style: Paint = paint, lineHeight: Float = 18f) {
        val words = value.split(Regex("\\s+"))
        var line = ""
        words.forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (style.measureText(candidate) > 515f && line.isNotEmpty()) {
                if (y > 790f) nextPage()
                page.canvas.drawText(line, 40f, y, style)
                y += lineHeight
                line = word
            } else line = candidate
        }
        if (line.isNotEmpty()) {
            if (y > 790f) nextPage()
            page.canvas.drawText(line, 40f, y, style)
            y += lineHeight
        }
    }
    val subjectByQuestion = questions.associate {
        it["_id"]?.toString().orEmpty() to it["mapel"]?.toString().orEmpty()
    }
    fun score(row: Map<String, Any>) = (row["nilai"] as? Number)?.toInt() ?: 0
    fun stars(row: Map<String, Any>) = (row["bintang"] as? Number)?.toInt() ?: 0
    try {
        writeLine("LAPORAN HASIL BELAJAR - CINTA ILMU", headingPaint, 25f)
        writeLine("Kelas 2 SD • Rekap pengumpulan tugas")
        writeLine("Jumlah pengumpulan: ${rows.size}")
        y += 10f
        writeLine("REKAP PER MATA PELAJARAN", sectionPaint, 20f)
        subjects.forEach { subjectName ->
            val subjectRows = rows.filter { subjectByQuestion[it["soalId"]?.toString().orEmpty()] == subjectName }
            val average = if (subjectRows.isEmpty()) 0 else subjectRows.map(::score).average().toInt()
            writeLine("$subjectName: ${subjectRows.size} jawaban • rata-rata $average • ${subjectRows.sumOf(::stars)} bintang")
        }
        y += 12f
        writeLine("RINCIAN JAWABAN SISWA", sectionPaint, 20f)
        rows.forEachIndexed { index, row ->
            val subjectName = subjectByQuestion[row["soalId"]?.toString().orEmpty()]?.ifBlank { "Belum diketahui" } ?: "Belum diketahui"
            writeLine("${index + 1}. ${row["namaSiswa"] ?: "Siswa"} • ${row["judulSoal"] ?: "Tugas"}", sectionPaint)
            writeLine("Mapel: $subjectName")
            writeLine("Jawaban: ${row["jawaban"] ?: "-"} • Nilai: ${row["nilai"] ?: "-"} • Bintang: ${stars(row)}")
            y += 6f
        }
        pdf.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) }
            ?: throw IllegalStateException("File laporan tidak dapat disimpan.")
    } finally {
        pdf.close()
    }
}