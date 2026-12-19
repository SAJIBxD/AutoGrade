package com.autograde.ui.profile

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.autograde.BuildConfig
import com.autograde.R
import com.autograde.data.model.Profile
import com.autograde.ui.ProfileUiState
import com.autograde.ui.components.CardShape
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AmberText
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.GreenText
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Line
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.RedText
import com.autograde.ui.theme.Surface
import com.autograde.ui.theme.auroraBackground
import java.text.SimpleDateFormat
import java.util.Locale

private data class SectionHeader(val label: String, @DrawableRes val imageResId: Int)

/**
 * A minimal, settings-style profile page. Identity, personal details and
 * account settings are grouped into compact cards; there are no exam
 * statistics here (they belong on Home) and no gamification.
 */
@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onUploadPhoto: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profile = uiState.profile
    val displayName = profile?.let {
        listOfNotNull(it.firstName, it.lastName)
            .asSequence()
            .filter { name -> name.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Unnamed user" }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .auroraBackground()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Text(
            "Profile",
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Ink,
            letterSpacing = (-0.4).sp,
        )
        Text(
            "Your account and app settings",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Muted,
        )
        Spacer(Modifier.height(16.dp))

        ProfileHeader(
            profile = profile,
            displayName = displayName,
            onUploadPhoto = onUploadPhoto,
        )
        Spacer(Modifier.height(14.dp))

        SettingsCard(
            header = SectionHeader("PERSONAL", R.drawable.ic_tab_profile),
            rows = listOf(
                SettingsRow("Email", profile?.email?.takeIf { it.isNotBlank() } ?: "Not set"),
                SettingsRow("Phone", profile?.phone?.takeIf { it.isNotBlank() } ?: "Not set"),
                SettingsRow("Date of birth", formatDob(profile?.dateOfBirth) ?: "Not set"),
                SettingsRow("Gender", genderLabel(profile?.gender) ?: "Not set"),
            ),
        )
        Spacer(Modifier.height(12.dp))

        SettingsCard(
            header = SectionHeader("ACCOUNT", R.drawable.school),
            rows = listOf(
                SettingsRow("Account type", profile?.userType?.let { labelFor(it) } ?: "Not set"),
                SettingsRow("Version", BuildConfig.VERSION_NAME),
            ),
        )
        Spacer(Modifier.height(20.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Surface,
            border = BorderStroke(1.dp, Line),
        ) {
            Text(
                if (uiState.loading) "Signing out…" else "Sign out",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = RedText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !uiState.loading) { onLogout() }
                    .padding(vertical = 15.dp),
            )
        }
    }
}

/** Plain identity card: avatar with an edit affordance, name, email and role. */
@Composable
private fun ProfileHeader(
    profile: Profile?,
    displayName: String?,
    onUploadPhoto: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                val imageUrl = profile?.imageUrl
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onUploadPhoto)
                        .background(AccentSoft),
                ) {
                    if (imageUrl.isNullOrBlank()) {
                        if (displayName.isNullOrBlank()) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = Accent,
                                modifier = Modifier.size(28.dp),
                            )
                        } else {
                            Text(
                                displayName?.take(1)?.uppercase() ?: "",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = Accent,
                            )
                        }
                    } else {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .matchParentSize()
                                .clip(CircleShape),
                        )
                    }
                }
                // Small "change photo" badge in the corner of the avatar.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Accent)
                        .clickable(onClick = onUploadPhoto),
                ) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "Change photo",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }

            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    displayName ?: "Profile",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!profile?.email.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        profile?.email.orEmpty(),
                        fontSize = 13.sp,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        profile?.userType?.let { labelFor(it) } ?: "AutoGrade user",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Accent,
                    )
                    if (profile != null) {
                        VerifiedBadge(verified = profile.verified == true)
                    }
                }
            }
        }
    }
}

/** Dot + label, matching the StatusChip language used elsewhere. */
@Composable
private fun VerifiedBadge(verified: Boolean) {
    val tint = if (verified) GreenText else AmberText
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Text(
            if (verified) "Verified" else "Unverified",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
        )
    }
}

@Composable
private fun SettingsCard(
    header: SectionHeader,
    rows: List<SettingsRow>,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = Surface,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(id = header.imageResId),
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    header.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Muted,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.weight(1f),
                )
            }
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = Line, thickness = 1.dp)
                SettingsItem(row)
            }
        }
    }
}

@Composable
private fun SettingsItem(row: SettingsRow) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.title, fontSize = 15.sp, color = Ink, modifier = Modifier.weight(1f))
        Text(
            row.value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class SettingsRow(val title: String, val value: String)

/** `yyyy-MM-dd` from the API → "Dec 18, 2026"; falls back to the raw value. */
private fun formatDob(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    return runCatching {
        val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        iso.parse(value)?.let { date ->
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date)
        }
    }.getOrNull() ?: value
}

/** `male` / `female` / `others` → title case; unknown values are left as-is. */
private fun genderLabel(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    return when (value.lowercase()) {
        "male" -> "Male"
        "female" -> "Female"
        "others" -> "Others"
        else -> value.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Backend `user_type` values are `admin` and `user` (see
 * `backend/authorization/choices.py: USER_TYPE_CHOICES`).
 */
private fun labelFor(userType: String): String = when (userType.lowercase()) {
    "admin" -> "Administrator"
    "user" -> "User"
    else -> userType
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFB)
@Composable
private fun ProfileScreenPreview() {
    AutoGradeTheme {
        ProfileScreen(
            uiState = ProfileUiState(
                profile = Profile(
                    id = "1",
                    firstName = "Ada",
                    lastName = "Lovelace",
                    email = "ada@example.com",
                    phone = "+123456",
                    dateOfBirth = null,
                    gender = null,
                    userType = "user",
                    verified = true,
                    isActive = true,
                    imageUrl = null,
                ),
            ),
            onUploadPhoto = {},
            onLogout = {},
        )
    }
}
