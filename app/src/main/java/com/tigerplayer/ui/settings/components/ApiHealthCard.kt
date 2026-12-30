package com.tigerplayer.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.R
import com.tigerplayer.data.model.ApiEndpointStatus
import com.tigerplayer.data.model.ApiHealthState
import com.tigerplayer.ui.coverscreen.CoverScreenTestTags
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.TigerToxicLime

fun apiHealthBadgeColor(
    state: ApiHealthState,
    unknownColor: Color
): Color = when (state) {
    ApiHealthState.HEALTHY -> TigerToxicLime
    ApiHealthState.DEGRADED -> TigerNeonOrange
    ApiHealthState.UNCONFIGURED,
    ApiHealthState.UNREACHABLE -> TigerNeonRed
    ApiHealthState.CHECKING -> TigerCyberCyan
    ApiHealthState.UNKNOWN -> unknownColor
}

@Composable
fun ApiHealthCard(
    apiStatuses: List<ApiEndpointStatus>,
    isChecking: Boolean,
    accent: Color,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isCompact) 14.dp else 16.dp,
                vertical = if (isCompact) 10.dp else 16.dp
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.api_health_header),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    text = stringResource(R.string.api_health_summary, apiStatuses.count { it.isConfigured }, apiStatuses.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isCompact) 11.sp else MaterialTheme.typography.bodySmall.fontSize
                )
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !isChecking,
                shape = RoundedCornerShape(10.dp),
                contentPadding = if (isCompact) PaddingValues(horizontal = 12.dp, vertical = 6.dp) else ButtonDefaults.ContentPadding,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .then(if (isCompact) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                    .testTag(CoverScreenTestTags.SETTINGS_API_HEALTH_CHECK)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(if (isCompact) 4.dp else 6.dp))
                Text(
                    text = stringResource(if (isChecking) R.string.api_health_checking else R.string.api_health_check),
                    fontSize = if (isCompact) 10.sp else MaterialTheme.typography.labelLarge.fontSize,
                    fontWeight = if (isCompact) FontWeight.Black else FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        apiStatuses.forEach { api ->
            val badgeColor = apiHealthBadgeColor(
                state = api.healthState,
                unknownColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${api.name}  •  ${api.category}",
                        style = if (isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (isCompact) 1 else Int.MAX_VALUE,
                        overflow = if (isCompact) TextOverflow.Ellipsis else TextOverflow.Clip
                    )
                    Text(
                        text = "${api.endpointHost}  •  ${api.detail}",
                        style = if (isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = if (isCompact) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                        maxLines = if (isCompact) 2 else Int.MAX_VALUE,
                        overflow = if (isCompact) TextOverflow.Ellipsis else TextOverflow.Clip
                    )
                }
                Spacer(modifier = Modifier.width(if (isCompact) 6.dp else 8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.16f))
                        .padding(
                            horizontal = if (isCompact) 7.dp else 8.dp,
                            vertical = if (isCompact) 3.dp else 4.dp
                        )
                ) {
                    Text(
                        text = stringResource(api.healthState.labelRes).uppercase(locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Black,
                        fontSize = if (isCompact) 9.sp else 10.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (!isCompact) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
            }
        }
    }
}
