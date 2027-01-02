package id.tragulus.kerani.ui.theme

import androidx.compose.ui.graphics.Color

// Palet Kerani varian C "Kartu lembut" (dipilih Tuan 1 Jan 2027 dari mockup):
// latar abu hangat, kartu putih membulat berbayang halus, teks tinta hangat,
// dan satu aksen merah untuk rekaman. Nilai terang persis dari mockup
// (your_files/kerani-mockup-setting/index.html, .phone[data-variant="c"]);
// nilai gelap adalah padanan hangatnya supaya tema gelap tetap sekeluarga.

// --- Light Mode (mockup varian C) ---
val KeraniPrimaryLight = Color(0xFF141310) // --ink
val KeraniOnPrimaryLight = Color(0xFFFFFFFF)
val KeraniPrimaryContainerLight = Color(0xFFF4F3F1) // --bg
val KeraniOnPrimaryContainerLight = Color(0xFF141310)

val KeraniSecondaryLight = Color(0xFF55524B)
val KeraniOnSecondaryLight = Color(0xFFFFFFFF)
val KeraniSecondaryContainerLight = Color(0xFFF4F3F1)
val KeraniOnSecondaryContainerLight = Color(0xFF33302A)

val KeraniRecordingLight = Color(0xFFE5484D) // --red
val KeraniOnRecordingLight = Color(0xFFFFFFFF)
val KeraniRecordingContainerLight = Color(0xFFFDECEC)
val KeraniOnRecordingContainerLight = Color(0xFFC22E33)

val KeraniBackgroundLight = Color(0xFFF4F3F1) // --bg abu hangat
val KeraniOnBackgroundLight = Color(0xFF141310) // --ink
val KeraniSurfaceLight = Color(0xFFFFFFFF) // --card
val KeraniOnSurfaceLight = Color(0xFF141310)
// surfaceVariant = wadah tenggelam di atas kartu (seg, trek, nav aktif): sewarna latar.
val KeraniSurfaceVariantLight = Color(0xFFF4F3F1)
val KeraniOnSurfaceVariantLight = Color(0xFF7A766D) // --muted
val KeraniOutlineLight = Color(0xFFC9C3B6)
val KeraniOutlineVariantLight = Color(0xFFE9E5DC) // --hairline

val KeraniSuccessLight = Color(0xFF35604A)
val KeraniSuccessContainerLight = Color(0xFFEAF2EC)
val KeraniOnSuccessContainerLight = Color(0xFF35604A)

val KeraniErrorLight = Color(0xFFC22E33)
val KeraniOnErrorLight = Color(0xFFFFFFFF)
val KeraniErrorContainerLight = Color(0xFFFDECEC)
val KeraniOnErrorContainerLight = Color(0xFF7A161A)

val KeraniProcessingLight = Color(0xFF55524B)
val KeraniProcessingContainerLight = Color(0xFFF4F3F1)
val KeraniOnProcessingContainerLight = Color(0xFF33302A)

// Pemutar melayang di Detail: kartu tinta di tema terang.
val KeraniPlayerLight = Color(0xFF141310)
val KeraniOnPlayerLight = Color(0xFFFFFFFF)
val KeraniOnPlayerVariantLight = Color(0xFFC9C5BC)

// --- Dark Mode (padanan hangat varian C) ---
val KeraniPrimaryDark = Color(0xFFF2F0EB)
val KeraniOnPrimaryDark = Color(0xFF171512)
val KeraniPrimaryContainerDark = Color(0xFF2B2823)
val KeraniOnPrimaryContainerDark = Color(0xFFF2F0EB)

val KeraniSecondaryDark = Color(0xFFC9C5BC)
val KeraniOnSecondaryDark = Color(0xFF221F1B)
val KeraniSecondaryContainerDark = Color(0xFF2B2823)
val KeraniOnSecondaryContainerDark = Color(0xFFE8E4DA)

val KeraniRecordingDark = Color(0xFFE5484D)
val KeraniOnRecordingDark = Color(0xFFFFFFFF)
val KeraniRecordingContainerDark = Color(0xFF3A1517)
val KeraniOnRecordingContainerDark = Color(0xFFF6CDD0)

val KeraniBackgroundDark = Color(0xFF171512)
val KeraniOnBackgroundDark = Color(0xFFF2F0EB)
val KeraniSurfaceDark = Color(0xFF221F1B)
val KeraniOnSurfaceDark = Color(0xFFF2F0EB)
val KeraniSurfaceVariantDark = Color(0xFF2B2823)
val KeraniOnSurfaceVariantDark = Color(0xFFA8A29A)
val KeraniOutlineDark = Color(0xFF4A463F)
val KeraniOutlineVariantDark = Color(0xFF33302A)

val KeraniSuccessDark = Color(0xFF9CC8AC)
val KeraniSuccessContainerDark = Color(0xFF1E2E24)
val KeraniOnSuccessContainerDark = Color(0xFFC4E2CE)

val KeraniErrorDark = Color(0xFFFF7A7E)
val KeraniOnErrorDark = Color(0xFF450B06)
val KeraniErrorContainerDark = Color(0xFF3A1517)
val KeraniOnErrorContainerDark = Color(0xFFF6CDD0)

val KeraniProcessingDark = Color(0xFFC9C5BC)
val KeraniProcessingContainerDark = Color(0xFF2B2823)
val KeraniOnProcessingContainerDark = Color(0xFFE8E4DA)

// Pemutar melayang di tema gelap: kartu terangkat dari latar, bukan tinta terang.
val KeraniPlayerDark = Color(0xFF2B2823)
val KeraniOnPlayerDark = Color(0xFFF2F0EB)
val KeraniOnPlayerVariantDark = Color(0xFFA8A29A)

// Kata meragukan: kuning kecokelatan dari mockup penanda kata, beda dari merah rekaman dan sorotan Cari.
val KeraniDoubtLight = Color(0xFFA8650A)
val KeraniDoubtContainerLight = Color(0xFFFBF0DC)
val KeraniDoubtDark = Color(0xFFE3B15C)
val KeraniDoubtContainerDark = Color(0xFF3A2E18)
