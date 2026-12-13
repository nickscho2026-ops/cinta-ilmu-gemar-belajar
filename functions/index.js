const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

initializeApp();
const db = getFirestore();

exports.submitAnswer = onCall({ region: "asia-southeast2", enforceAppCheck: false }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Silakan login terlebih dahulu.");
  }

  const uid = request.auth.uid;
  const questionId = String(request.data?.questionId || "").trim();
  const answer = String(request.data?.answer || "").trim().toUpperCase();

  if (!questionId || questionId.length > 150 || !["A", "B", "C", "D"].includes(answer)) {
    throw new HttpsError("invalid-argument", "Data jawaban tidak valid.");
  }

  const profileRef = db.collection("users").doc(uid);
  const questionRef = db.collection("soal").doc(questionId);
  const keyRef = db.collection("kunci_soal").doc(questionId);
  const [profileSnap, questionSnap, keySnap] = await Promise.all([
    profileRef.get(), questionRef.get(), keyRef.get()
  ]);

  if (!profileSnap.exists || profileSnap.get("role") !== "siswa") {
    throw new HttpsError("permission-denied", "Hanya akun siswa yang dapat mengirim jawaban.");
  }
  if (!questionSnap.exists || !keySnap.exists) {
    throw new HttpsError("not-found", "Soal atau kunci jawaban tidak ditemukan.");
  }

  const correct = answer === String(keySnap.get("jawaban") || "").toUpperCase();
  const score = correct ? 100 : 0;
  const stars = correct ? 3 : 0;
  const submissionRef = db.collection("pengumpulan").doc(questionId + "_" + uid);

  const existingSubmission = await submissionRef.get();
  if (existingSubmission.exists) {
    throw new HttpsError("already-exists", "Tugas ini sudah pernah kamu kumpulkan.");
  }

  await submissionRef.create({
    soalId: questionId,
    judulSoal: questionSnap.get("judul") || "Tugas",
    namaSiswa: profileSnap.get("nama") || profileSnap.get("userId") || "Siswa",
    siswaUid: uid,
    jawaban: answer,
    nilai: score,
    bintang: stars,
    benar: correct,
    submittedAt: FieldValue.serverTimestamp()
  });

  return { score, stars, correct };
});
