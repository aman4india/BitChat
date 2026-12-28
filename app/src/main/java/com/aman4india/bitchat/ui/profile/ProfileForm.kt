package com.aman4india.bitchat.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aman4india.bitchat.ui.components.Avatar
import com.aman4india.bitchat.ui.components.drawRipples
import com.aman4india.bitchat.ui.components.scanPulse
import com.aman4india.bitchat.ui.theme.bitChat

/** Your avatar on the radio field, sending out the signal other phones will see. */
@Composable
fun ProfileHeader(
    state: ProfileState,
    onPictureSelected: (Uri) -> Unit,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.bitChat
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(onPictureSelected) }
    // The signal starts once there is a name to send.
    val pulse = scanPulse(state.name.isNotBlank() && state.shareProfileDuringDiscovery)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(colors.field, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .height(height)
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRipples(Offset(size.width / 2, size.height / 2), size.height / 2, pulse, colors.onField)
        }
        Box(
            Modifier.clickable(
                interactionSource = null,
                indication = ripple(bounded = false, color = colors.onField, radius = 66.dp),
                onClickLabel = "Choose a photo",
                role = Role.Button
            ) { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        ) {
            Avatar(id = "you", name = state.name, photoUri = state.profilePictureUri, size = 116.dp)
            Icon(
                Icons.Rounded.PhotoCamera,
                contentDescription = "Profile photo",
                tint = colors.field,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(36.dp)
                    .background(colors.onField, CircleShape)
                    .padding(7.dp)
            )
        }
    }
}

@Composable
fun ProfileFields(
    state: ProfileState,
    actions: ProfileActions,
    saveLabel: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OutlinedTextField(
            value = state.name,
            onValueChange = actions.onNameChange,
            label = { Text("Name") },
            singleLine = true,
            shape = shape,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.age,
            onValueChange = actions.onAgeChange,
            label = { Text("Age (optional)") },
            singleLine = true,
            shape = shape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.about,
            onValueChange = actions.onAboutChange,
            label = { Text("About (optional)") },
            minLines = 2,
            shape = shape,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .toggleable(
                    value = state.shareProfileDuringDiscovery,
                    role = Role.Switch,
                    onValueChange = actions.onShareChange
                )
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Show my profile to people nearby", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (state.shareProfileDuringDiscovery) {
                        "People in range see your name, age and about."
                    } else {
                        "People in range see \"BitChat User\" instead of your name."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = state.shareProfileDuringDiscovery, onCheckedChange = null)
        }
        Button(
            onClick = actions.onSave,
            enabled = state.canSave,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            } else {
                Text(saveLabel)
            }
        }
    }
}

data class ProfileActions(
    val onNameChange: (String) -> Unit = {},
    val onAgeChange: (String) -> Unit = {},
    val onAboutChange: (String) -> Unit = {},
    val onShareChange: (Boolean) -> Unit = {},
    val onSave: () -> Unit = {}
)

fun ProfileViewModel.actions() = ProfileActions(
    onNameChange = ::onNameChange,
    onAgeChange = ::onAgeChange,
    onAboutChange = ::onAboutChange,
    onShareChange = ::onDiscoveryPrivacyChange,
    onSave = ::saveProfile
)
