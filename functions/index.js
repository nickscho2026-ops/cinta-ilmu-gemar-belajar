const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { logger } = require("firebase-functions");

initializeApp();

const db = getFirestore();
const REGION = "asia-southeast2";
const VALID_ANSWERS = ["A", "B", "C", "D"];

/**
 * Siswa mengirim jawaban melalui callable function ini.
 * Kunci jawaban hanya dibaca di server dari koleksi kunci_soal.
 * Aplikasi siswa tidak pernah menerima isi dokumen kunci_soal.
 */
exports.submitAnswer = onCall(
  {
    region: REGION,
    enforceAppCheck: false,
    timeoutSeconds: 30,
    memory: "256MiB"
  },
  async (request) => {
    // 1. Pastikan pengguna sudah login.
    if (!request.auth || !request.auth.uid) {
      throw new HttpsError(
        "unauthenticated",
        "Sesi login berakhir. Silakan masuk kembali."
      );
    }

    const uid = request.auth.uid;
    const questionId =
      typeof request.data?.questionId === "string"
        ? request.data.questionId.trim()
        : "";
    const answer =
      typeof request.data?.answer === "string"
        ? request.data.answer.trim().toUpperCase()
        : "";

    // 2. Validasi input.
    if (
      !questionId ||
      questionId.length > 150 ||
      !VALID_ANSWERS.includes(answer)
    ) {
      throw new HttpsError(
        "invalid-argument",
        "Data jawaban tidak valid. Pilih salah satu jawaban A, B, C, atau D."
      );
    }

    const profileRef = db.collection("users").doc(uid);
    const questionRef = db.collection("soal").doc(questionId);
    const keyRef = db.collection("kunci_soal").doc(questionId);
    const submissionRef = db
      .collection("pengumpulan")
      .doc(questionId + "_" + uid);

    try {
      // 3. Baca dan simpan dalam transaksi agar tidak terjadi pengiriman ganda.
      const result = await db.runTransaction(async (transaction) => {
        const [profileSnap, questionSnap, keySnap, submissionSnap] =
          await Promise.all([
            transaction.get(profileRef),
            transaction.get(questionRef),
            transaction.get(keyRef),
            transaction.get(submissionRef)
          ]);

        // 4. Periksa profil siswa.
        if (!profileSnap.exists || profileSnap.get("role") !== "siswa") {
          throw new HttpsError(
            "permission-denied",
            "Akun ini tidak terdaftar sebagai siswa."
          );
        }

        // 5. Bedakan soal yang tidak ada dengan kunci yang belum dibuat.
        if (!questionSnap.exists) {
          throw new HttpsError(
            "not-found",
            "Data soal tidak ditemukan. Minta guru memeriksa soal ini."
          );
        }

        if (!keySnap.exists || !keySnap.get("jawaban")) {
          throw new HttpsError(
            "failed-precondition",
            "Kunci jawaban untuk soal ini belum tersedia. Minta guru membuka menu Muat/Edit lalu menyimpan kembali soal beserta kunci jawabannya."
          );
        }

        const correctAnswer = String(keySnap.get("jawaban"))
          .trim()
          .toUpperCase();

        if (!VALID_ANSWERS.includes(correctAnswer)) {
          throw new HttpsError(
            "failed-precondition",
            "Format kunci jawaban soal tidak valid. Minta guru memperbaiki kunci jawaban."
          );
        }

        // 6. Tolak pengiriman kedua untuk soal yang sama.
        if (submissionSnap.exists) {
          throw new HttpsError(
            "already-exists",
            "Tugas ini sudah pernah kamu kumpulkan."
          );
        }

        const correct = answer === correctAnswer;
        const score = correct ? 100 : 0;
        const stars = correct ? 5 : 0;

        const submission = {
          soalId: questionId,
          judulSoal: questionSnap.get("judul") || "Tugas",
          namaSiswa:
            profileSnap.get("nama") ||
            profileSnap.get("userId") ||
            "Siswa",
          siswaUid: uid,
          jawaban: answer,
          nilai: score,
          bintang: stars,
          benar: correct,
          statusPemeriksaan: "otomatis",
          submittedAt: FieldValue.serverTimestamp()
        };

        transaction.create(submissionRef, submission);

        return { score, stars, correct };
      });

      logger.info("Jawaban siswa berhasil diproses", {
        uid,
        questionId,
        correct: result.correct
      });

      return {
        success: true,
        score: result.score,
        stars: result.stars,
        correct: result.correct,
        message: result.correct
          ? "Hebat! Jawabanmu benar."
          : "Terima kasih sudah mencoba. Tetap semangat belajar!"
      };
    } catch (error) {
      // Teruskan error yang memang sudah diberi kode oleh aplikasi.
      if (error instanceof HttpsError) {
        throw error;
      }

      logger.error("Gagal memproses jawaban siswa", {
        uid,
        questionId,
        error: error?.message || String(error)
      });

      throw new HttpsError(
        "internal",
        "Terjadi gangguan saat menyimpan jawaban. Coba lagi beberapa saat."
      );
    }
  }
);
