package id.ranah.cintailmu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF142B52)
private val Blue = Color(0xFF2878D0)
private val subjects = listOf(
    "Bahasa Indonesia" to "Belajar membaca, menulis, dan memahami teks.",
    "Matematika" to "Berlatih angka, operasi hitung, dan pemecahan masalah.",
    "IPAS" to "Mengenal alam, tubuh, lingkungan, dan masyarakat.",
    "Pendidikan Pancasila" to "Belajar nilai Pancasila dan hidup bersama.",
    "Bahasa Inggris" to "Mengenal kosakata dan percakapan sederhana.",
    "Seni Budaya" to "Mengeksplorasi seni, musik, dan kreativitas."
)
private data class Question(val prompt:String,val choices:List<String>,val answer:Int,val explain:String)
private val quizzes = listOf(
    Question("Berapakah hasil 7 + 5?", listOf("10","11","12","13"),2,"7 ditambah 5 sama dengan 12."),
    Question("Planet tempat kita tinggal adalah ...", listOf("Mars","Bumi","Venus","Jupiter"),1,"Kita tinggal di planet Bumi."),
    Question("Lambang negara Indonesia adalah ...", listOf("Garuda Pancasila","Harimau","Merpati","Komodo"),0,"Lambang negara Indonesia adalah Garuda Pancasila.")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CintaIlmuApp() }
    }
}

@Composable
fun CintaIlmuApp() {
    var selected by remember { mutableStateOf<String?>(null) }
    var quizIndex by remember { mutableIntStateOf(-1) }
    var score by remember { mutableIntStateOf(0) }
    var answered by remember { mutableStateOf(false) }
    var chosen by remember { mutableIntStateOf(-1) }
    MaterialTheme(colorScheme = lightColorScheme(primary=Navy, secondary=Blue, background=Color(0xFFF4F7FC))) {
        Surface(Modifier.fillMaxSize(), color=Color(0xFFF4F7FC)) {
            if (quizIndex >= 0) {
                val q=quizzes[quizIndex]
                Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Text("KUIS CERDAS", color=Blue, fontWeight=FontWeight.Bold)
                    Text("Soal ${quizIndex+1} dari ${quizzes.size}", color=Navy)
                    LinearProgressIndicator(progress={(quizIndex+1).toFloat()/quizzes.size}, modifier=Modifier.fillMaxWidth())
                    Card(shape=RoundedCornerShape(20.dp)) { Text(q.prompt, Modifier.padding(20.dp), fontSize=22.sp, fontWeight=FontWeight.Bold, color=Navy) }
                    q.choices.forEachIndexed { i, choice ->
                        Card(Modifier.fillMaxWidth().clickable(enabled=!answered) { chosen=i; answered=true; if(i==q.answer) score++ }, colors=CardDefaults.cardColors(containerColor=if(answered && i==q.answer) Color(0xFFDDF5E5) else if(answered && i==chosen) Color(0xFFFFE5E5) else Color.White)) {
                            Text(choice, Modifier.padding(17.dp), fontSize=17.sp)
                        }
                    }
                    if(answered) {
                        Text(if(chosen==q.answer) "Hebat! Jawaban benar ⭐" else "Belum tepat. ${q.explain}", color=Navy)
                        Button(onClick={ if(quizIndex==quizzes.lastIndex) quizIndex=-2 else quizIndex++; answered=false; chosen=-1 }, modifier=Modifier.fillMaxWidth()) { Text(if(quizIndex==quizzes.lastIndex) "Lihat hasil" else "Soal berikutnya") }
                    }
                    TextButton(onClick={quizIndex=-1; answered=false; chosen=-1}) { Text("Kembali ke beranda") }
                }
            } else if (quizIndex == -2) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
                    Text("KUIS SELESAI!", fontSize=26.sp, fontWeight=FontWeight.Bold, color=Navy)
                    Text("Nilai kamu: ${score*100/quizzes.size}", fontSize=32.sp, color=Blue, fontWeight=FontWeight.Bold)
                    Text("⭐".repeat(score.coerceAtLeast(1)), fontSize=30.sp)
                    Button(onClick={quizIndex=-1;score=0}) { Text("Kembali belajar") }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding=PaddingValues(18.dp), verticalArrangement=Arrangement.spacedBy(13.dp)) {
                    item {
                        Card(colors=CardDefaults.cardColors(containerColor=Navy), shape=RoundedCornerShape(24.dp)) {
                            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                                Text("📚 CINTA ILMU", color=Color.White, fontWeight=FontWeight.Bold, fontSize=14.sp)
                                Text("Gemar Belajar", color=Color.White, fontSize=28.sp, fontWeight=FontWeight.Bold)
                                Text("Belajar menyenangkan, raih prestasi!", color=Color(0xFFD9E8FF))
                            }
                        }
                    }
                    item { Text("Pilih Mata Pelajaran", fontSize=21.sp, fontWeight=FontWeight.Bold, color=Navy) }
                    items(subjects.size) { index ->
                        val s=subjects[index]
                        Card(Modifier.fillMaxWidth().clickable { selected=s.first }, colors=CardDefaults.cardColors(containerColor=Color.White), shape=RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(17.dp)) {
                                Text(s.first, fontWeight=FontWeight.Bold, fontSize=18.sp, color=Navy)
                                Text(s.second, color=Color.DarkGray)
                                if(selected==s.first) Text("Materi: ${s.second} Yuk baca dan pahami, lalu uji pengetahuanmu melalui kuis!", color=Blue, modifier=Modifier.padding(top=8.dp))
                            }
                        }
                    }
                    item {
                        Card(colors=CardDefaults.cardColors(containerColor=Color(0xFFE5F0FF)), shape=RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(18.dp)) {
                                Text("🎯 Uji Kemampuanmu", fontSize=19.sp, fontWeight=FontWeight.Bold, color=Navy)
                                Text("Jawab 3 soal latihan dan kumpulkan bintang.")
                                Button(onClick={quizIndex=0;score=0;answered=false;chosen=-1}, modifier=Modifier.fillMaxWidth()) { Text("Mulai Kuis") }
                            }
                        }
                    }
                    item { Text("Terus semangat belajar! 🌟", Modifier.padding(8.dp), color=Navy, fontWeight=FontWeight.Bold) }
                }
            }
        }
    }
}
