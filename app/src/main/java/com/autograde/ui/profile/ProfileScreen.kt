package com.autograde.ui.profile

import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.autograde.R
import com.autograde.data.model.Profile
import com.autograde.ui.ProfileUiState
import com.autograde.ui.components.ElCard
import com.autograde.ui.components.MessageBanner
import com.autograde.ui.theme.Accent
import com.autograde.ui.theme.AccentSoft
import com.autograde.ui.theme.AutoGradeTheme
import com.autograde.ui.theme.Bg
import com.autograde.ui.theme.Ink
import com.autograde.ui.theme.Muted
import com.autograde.ui.theme.Typography

private data class SectionHeader(val label: String, @DrawableRes val imageResId: Int)

/**
 * A minimal, settings-style profile page. Identity, institution and app
 * settings are grouped into compact cards; there are no exam statistics here
 * (they belong on Home) and no gamification.
 */
@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    statusText: String?,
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
            .background(Bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(20.dp),
    ) {
        Text("Profile", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(16.dp))

        // 1. Profile header
        ProfileHeader(
            profile = profile,
            displayName = displayName,
            onUploadPhoto = onUploadPhoto,
        )
        Spacer(Modifier.height(16.dp))

        // 2. Institution
        ElCard {
            SettingsGroup(
                header = SectionHeader("Institution", R.drawable.school),
                rows = listOf(
                    SettingsRow("Institution", profile?.userType?.let { labelFor(it) } ?: "Not set"),
                    SettingsRow("Role", "Teacher"),
                ),
            )
        }
        Spacer(Modifier.height(16.dp))

        // 3. Preferences
        ElCard {
            SettingsGroup(
                header = SectionHeader("Preferences", R.drawable.tune),
                rows = listOf(
                    SettingsRow("Language", "English"),
                    SettingsRow("Notifications", "Manage alerts"),
                    SettingsRow("Appearance", "Light"),
                ),
            )
        }
        Spacer(Modifier.height(16.dp))

        // 4. Account & support
        ElCard {
            SettingsGroup(
                header = SectionHeader("Account", R.drawable.info),
                rows = listOf(
                    SettingsRow("Help & support", "FAQs"),
                    SettingsRow("About AutoGrade", "Version 1.0"),
                ),
            )
        }
        Spacer(Modifier.height(16.dp))

        // 4. Sign out
        Text(
            "Sign out",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = !uiState.loading) { onLogout() }
                .padding(vertical = 16.dp),
        )
    }
}

/** Compact header: avatar with an edit affordance, name and email. */
@Composable
private fun ProfileHeader(
    profile: Profile?,
    displayName: String?,
    onUploadPhoto: () -> Unit,
) {
    ElCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                val imageUrl = profile?.imageUrl
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onUploadPhoto)
                        .then(if (imageUrl.isNullOrBlank()) Modifier.background(AccentSoft) else Modifier),
                ) {
                    if (imageUrl.isNullOrBlank()) {
                        Text(
                            displayName?.take(1)?.uppercase() ?: "?",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Accent,
                        )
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
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Accent)
                        .clickable(onClick = onUploadPhoto),
                ) {
                    Text("✎", fontSize = 11.sp, color = Color.White)
                }
            }

            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(displayName ?: "Profile", style = Typography.titleMedium)
                Text(profile?.email.orEmpty(), style = Typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Teacher account",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Muted,
                )
            }
        }
    }
}

/** A settings card body: a group label, then clickable-looking rows. */
@Composable
private fun SettingsGroup(
    header: SectionHeader,
    rows: List<SettingsRow>,
) {
    SettingsRowHeader(header)
    rows.forEach { SettingsItem(it) }
}

@Composable
private fun SettingsRowHeader(header: SectionHeader) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            header.label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Muted,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            painter = painterResource(id = header.imageResId),
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsItem(row: SettingsRow) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.title, fontSize = 15.sp, color = Ink, modifier = Modifier.weight(1f))
        Text(
            row.value,
            fontSize = 13.sp,
            color = Muted,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(4.dp))
        Text("›", fontSize = 18.sp, fontWeight = FontWeight.Light, color = Muted)
    }
}

private data class SettingsRow(val title: String, val value: String)

/** Maps the backend user_type to a human label; "student" shows as Teacher here. */
private fun labelFor(userType: String): String = when (userType.lowercase()) {
    "student" -> "Teacher"
    "teacher", "lecturer" -> "Instructor"
    else -> userType
}

@Preview(showBackground = true, backgroundColor = 0xFFF6F6FB)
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
                    userType = "student",
                    verified = true,
                    isActive = true,
                    imageUrl = null,
                ),
            ),
            statusText = null,
            onUploadPhoto = {},
            onLogout = {},
        )
    }
}
