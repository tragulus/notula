package com.nousfercorp.triferNoter.ui.theme

import androidx.compose.ui.graphics.Color

// Palet Kerani varian C "Kartu lembut" (dipilih Tuan 1 Jan 2027 dari mockup):
// latar abu hangat, kartu putih membulat berbayang halus, teks tinta hangat,
// dan satu aksen merah untuk rekaman. Nilai terang persis dari mockup
// (your_files/kerani-mockup-setting/index.html, .phone[data-variant="c"]);
// nilai gelap adalah padanan hangatnya supaya tema gelap tetap sekeluarga.
// Nama simbol dipertahankan dari Trifer Noter agar tidak ada referensi yang putus.

// --- Light Mode (mockup varian C) ---
val TriferPrimaryLight = Color(0xFF141310) // --ink
val TriferOnPrimaryLight = Color(0xFFFFFFFF)
val TriferPrimaryContainerLight = Color(0xFFF4F3F1) // --bg
val TriferOnPrimaryContainerLight = Color(0xFF141310)

val TriferSecondaryLight = Color(0xFF55524B)
val TriferOnSecondaryLight = Color(0xFFFFFFFF)
val TriferSecondaryContainerLight = Color(0xFFF4F3F1)
val TriferOnSecondaryContainerLight = Color(0xFF33302A)

val TriferRecordingLight = Color(0xFFE5484D) // --red
val TriferOnRecordingLight = Color(0xFFFFFFFF)
val TriferRecordingContainerLight = Color(0xFFFDECEC)
val TriferOnRecordingContainerLight = Color(0xFFC22E33)

val TriferBackgroundLight = Color(0xFFF4F3F1) // --bg abu hangat
val TriferOnBackgroundLight = Color(0xFF141310) // --ink
val TriferSurfaceLight = Color(0xFFFFFFFF) // --card
val TriferOnSurfaceLight = Color(0xFF141310)
// surfaceVariant = wadah tenggelam di atas kartu (seg, trek, nav aktif): sewarna latar.
val TriferSurfaceVariantLight = Color(0xFFF4F3F1)
val TriferOnSurfaceVariantLight = Color(0xFF7A766D) // --muted
val TriferOutlineLight = Color(0xFFC9C3B6)
val TriferOutlineVariantLight = Color(0xFFE9E5DC) // --hairline

val TriferSuccessLight = Color(0xFF35604A)
val TriferSuccessContainerLight = Color(0xFFEAF2EC)
val TriferOnSuccessContainerLight = Color(0xFF35604A)

val TriferErrorLight = Color(0xFFC22E33)
val TriferOnErrorLight = Color(0xFFFFFFFF)
val TriferErrorContainerLight = Color(0xFFFDECEC)
val TriferOnErrorContainerLight = Color(0xFF7A161A)

val TriferProcessingLight = Color(0xFF55524B)
val TriferProcessingContainerLight = Color(0xFFF4F3F1)
val TriferOnProcessingContainerLight = Color(0xFF33302A)

// Pemutar melayang di Detail: kartu tinta di tema terang.
val TriferPlayerLight = Color(0xFF141310)
val TriferOnPlayerLight = Color(0xFFFFFFFF)
val TriferOnPlayerVariantLight = Color(0xFFC9C5BC)

// --- Dark Mode (padanan hangat varian C) ---
val TriferPrimaryDark = Color(0xFFF2F0EB)
val TriferOnPrimaryDark = Color(0xFF171512)
val TriferPrimaryContainerDark = Color(0xFF2B2823)
val TriferOnPrimaryContainerDark = Color(0xFFF2F0EB)

val TriferSecondaryDark = Color(0xFFC9C5BC)
val TriferOnSecondaryDark = Color(0xFF221F1B)
val TriferSecondaryContainerDark = Color(0xFF2B2823)
val TriferOnSecondaryContainerDark = Color(0xFFE8E4DA)

val TriferRecordingDark = Color(0xFFE5484D)
val TriferOnRecordingDark = Color(0xFFFFFFFF)
val TriferRecordingContainerDark = Color(0xFF3A1517)
val TriferOnRecordingContainerDark = Color(0xFFF6CDD0)

val TriferBackgroundDark = Color(0xFF171512)
val TriferOnBackgroundDark = Color(0xFFF2F0EB)
val TriferSurfaceDark = Color(0xFF221F1B)
val TriferOnSurfaceDark = Color(0xFFF2F0EB)
val TriferSurfaceVariantDark = Color(0xFF2B2823)
val TriferOnSurfaceVariantDark = Color(0xFFA8A29A)
val TriferOutlineDark = Color(0xFF4A463F)
val TriferOutlineVariantDark = Color(0xFF33302A)

val TriferSuccessDark = Color(0xFF9CC8AC)
val TriferSuccessContainerDark = Color(0xFF1E2E24)
val TriferOnSuccessContainerDark = Color(0xFFC4E2CE)

val TriferErrorDark = Color(0xFFFF7A7E)
val TriferOnErrorDark = Color(0xFF450B06)
val TriferErrorContainerDark = Color(0xFF3A1517)
val TriferOnErrorContainerDark = Color(0xFFF6CDD0)

val TriferProcessingDark = Color(0xFFC9C5BC)
val TriferProcessingContainerDark = Color(0xFF2B2823)
val TriferOnProcessingContainerDark = Color(0xFFE8E4DA)

// Pemutar melayang di tema gelap: kartu terangkat dari latar, bukan tinta terang.
val TriferPlayerDark = Color(0xFF2B2823)
val TriferOnPlayerDark = Color(0xFFF2F0EB)
val TriferOnPlayerVariantDark = Color(0xFFA8A29A)
