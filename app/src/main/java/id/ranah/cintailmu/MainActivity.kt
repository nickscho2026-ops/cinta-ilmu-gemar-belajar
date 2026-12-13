package id.ranah.cintailmu

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.security.MessageDigest

private val Navy = Color(0xFF142B52)
private val Blue = Color(0xFF2878D0)
private val Page = Color(0xFFF3F6FC)
private val Subjects = listOf("Bahasa Indonesia", "Matematika", "Pendidikan Pancasila", "IPAS", "Seni dan Budaya", "PJOK")

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CintaIlmuApp(::authenticateTeacher) }
    }

    private fun authenticateTeacher(onResult: (Boolean, String) -> Unit) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
        val manager = BiometricManager.from(this)
        when (manager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                onResult(false, "Daftarkan sidik jari atau wajah di pengaturan keamanan HP terlebih dahulu.")
                return
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                onResult(false, "HP ini tidak memiliki sensor biometrik yang didukung.")
                return
            }
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                onResult(false, "Sensor biometrik sedang tidak tersedia. Coba lagi.")
                return
            }
            else -> {
                onResult(false, "Biometrik belum siap digunakan di perangkat ini.")
                return
            }
        }
        val prompt = BiometricPrompt(this, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(true, "")
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onResult(false, errString.toString())
            }
            override fun onAuthenticationFailed() {
                Toast.makeText(this@MainActivity, "Biometrik tidak cocok. Coba lagi.", Toast.LENGTH_SHORT).show()
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Login Guru")
            .setSubtitle("Gunakan sidik jari atau pengenalan wajah")
            .setAllowedAuthenticators(authenticators)
            .setNegativeButtonText("Batal")
            .build()
        prompt.authenticate(info)
    }
}

private fun pinHash(pin: String): String =
    MessageDigest.getInstance("SHA-256").digest(pin.toByteArray()).joinToString("") { "%02x".format(it) }

private fun studentPrefs(context: android.content.Context) =
    context.getSharedPreferences("cinta_ilmu_students", android.content.Context.MODE_PRIVATE)

@Composable
private fun CintaIlmuApp(authenticateTeacher: ((Boolean, String) -> Unit) -> Unit) {
    val context = LocalContext.current
    var page by remember { mutableStateOf("login") }
    var role by remember { mutableStateOf("siswa") }
    var userId by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var signedStudent by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    MaterialTheme(colorScheme = lightColorScheme(primary = Navy, secondary = Blue, background = Page)) {
        Surface(Modifier.fillMaxSize(), color = Page) {
            when (page) {
                "login" -> LoginScreen(
                    role, { role = it; message = "" }, userId, { userId = it },
                    pin, { pin = it }, message,
                    onStudentLogin = {
                        val prefs = studentPrefs(context)
                        val stored = prefs.getString("student_${userId.trim()}", null)
                        val disabled = prefs.getBoolean("disabled_${userId.trim()}", false)
                        if (stored != null && stored == pinHash(pin) && !disabled) {
                            signedStudent = userId.trim()
                            page = "student"
                            message = ""
                            pin = ""
                        } else message = "User ID atau PIN salah, atau akun dinonaktifkan."
                    },
                    onTeacherLogin = {
                        authenticateTeacher { ok, error ->
                            if (ok) { page = "teacher"; message = "" }
                            else message = error
                        }
                    }
                )
                "teacher" -> TeacherScreen(
                    refresh, onAdd = { id, newPin ->
                        val key = "student_${id.trim()}"
                        studentPrefs(context).edit().putString(key, pinHash(newPin))
                            .putBoolean("disabled_${id.trim()}", false).apply()
                        refresh++
                    },
                    onDisable = { id, disabled ->
                        studentPrefs(context).edit().putBoolean("disabled_$id", disabled).apply()
                        refresh++
                    },
                    onDelete = { id ->
                        studentPrefs(context).edit().remove("student_$id").remove("disabled_$id").apply()
                        refresh++
                    },
                    onLogout = { page = "login"; role = "siswa"; userId = ""; pin = "" }
                )
                "student" -> StudentScreen(signedStudent) { page = "login"; signedStudent = ""; userId = ""; pin = "" }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    role: String, onRole: (String) -> Unit, userId: String, onUserId: (String) -> Unit,
    pin: String, onPin: (String) -> Unit, message: String,
    onStudentLogin: () -> Unit, onTeacherLogin: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("📚", fontSize = 54.sp)
        Text("Cinta Ilmu", fontSize = 30.sp, color = Navy, fontWeight = FontWeight.ExtraBold)
        Text("Gemar Belajar • Kelas 2 SD", color = Blue, fontSize = 15.sp)
        Spacer(Modifier.height(26.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Masuk ke aplikasi", fontSize = 21.sp, color = Navy, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = role == "siswa", onClick = { onRole("siswa") }, label = { Text("Siswa") })
                    FilterChip(selected = role == "guru", onClick = { onRole("guru") }, label = { Text("Guru") })
                }
                if (role == "siswa") {
                    OutlinedTextField(value = userId, onValueChange = onUserId, label = { Text("User ID dari guru") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = onPin, label = { Text("PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    Button(onClick = onStudentLogin, modifier = Modifier.fillMaxWidth()) { Text("Masuk sebagai Siswa") }
                    Text("Minta User ID dan PIN kepada guru.", color = Color.Gray, fontSize = 12.sp)
                } else {
                    Text("Guru masuk menggunakan biometrik yang tersedia di HP (sidik jari atau wajah).", color = Color.DarkGray)
                    Button(onClick = onTeacherLogin, modifier = Modifier.fillMaxWidth()) { Text("🔐  Login Guru dengan Biometrik") }
                    Text("Pastikan biometrik guru sudah didaftarkan di pengaturan keamanan Android.", color = Color.Gray, fontSize = 12.sp)
                }
                if (message.isNotBlank()) Text(message, color = Color(0xFFB3261E), fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Belajar dengan semangat, tumbuh menjadi hebat! ⭐", color = Navy, fontSize = 13.sp)
    }
}

@Composable
private fun TeacherScreen(
    refresh: Int, onAdd: (String, String) -> Unit,
    onDisable: (String, Boolean) -> Unit, onDelete: (String) -> Unit, onLogout: () -> Unit
) {
    val context = LocalContext.current
    val students = remember(refresh) {
        studentPrefs(context).all.keys.filter { it.startsWith("student_") }.map { it.removePrefix("student_") }.sorted()
    }
    var id by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            HeaderCard("Dashboard Guru", "Kelola akun siswa kelas 2 SD")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Buat akun siswa", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Navy)
                    OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("User ID siswa") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN angka (4–8 digit)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        if (id.trim().length < 3 || pin.length !in 4..8) {
                            Toast.makeText(context, "User ID minimal 3 karakter dan PIN 4–8 angka.", Toast.LENGTH_LONG).show()
                        } else {
                            onAdd(id.trim(), pin)
                            Toast.makeText(context, "Akun siswa disimpan di perangkat ini.", Toast.LENGTH_SHORT).show()
                            id = ""; pin = ""
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Simpan Akun Siswa") }
                    Text("Jika User ID sudah ada, menyimpan ulang akan mengganti PIN.", color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
        item { Text("Daftar siswa (${students.size})", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Navy) }
        if (students.isEmpty()) item { Text("Belum ada akun siswa. Buat akun pertama di atas.", color = Color.Gray) }
        items(students) { student ->
            val disabled = studentPrefs(context).getBoolean("disabled_$student", false)
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(student, fontWeight = FontWeight.Bold, color = Navy, fontSize = 17.sp)
                    Text(if (disabled) "Akun dinonaktifkan" else "Akun aktif", color = if (disabled) Color.Red else Color(0xFF27834A))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onDisable(student, !disabled) }) { Text(if (disabled) "Aktifkan" else "Nonaktifkan") }
                        TextButton(onClick = {
                            onDelete(student)
                            Toast.makeText(context, "Akun dihapus.", Toast.LENGTH_SHORT).show()
                        }) { Text("Hapus", color = Color.Red) }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE5F0FF))) {
                Text("Catatan: versi awal ini menyimpan akun di HP guru. Sinkronisasi online, unggah materi, pengumpulan tugas, dan nilai lintas perangkat perlu dihubungkan ke server/database sebelum dipakai oleh kelas sebenarnya.", Modifier.padding(16.dp), color = Navy, fontSize = 13.sp)
            }
        }
        item { OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Keluar") } }
    }
}

@Composable
private fun StudentScreen(studentId: String, onLogout: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeaderCard("Halo, $studentId! 👋", "Selamat datang di ruang belajar") }
        item { Text("Mata pelajaran kelas 2", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Navy) }
        items(Subjects) { subject ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("📘", fontSize = 25.sp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(subject, fontWeight = FontWeight.Bold, color = Navy)
                        Text("Materi dan latihan akan tampil setelah guru membagikannya.", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            }
        }
        item { OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Keluar") } }
    }
}

@Composable
private fun HeaderCard(title: String, subtitle: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Navy), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("📚 CINTA ILMU", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Color(0xFFD9E8FF))
        }
    }
}
