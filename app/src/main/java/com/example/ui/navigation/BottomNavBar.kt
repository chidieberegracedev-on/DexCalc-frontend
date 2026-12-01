package com.example.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.homeRedesignPalette

@Composable
fun BottomNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    val palette = homeRedesignPalette(LocalDexColors.current.isDark)

    val items = listOf(
        BottomNavItem.Home,
        BottomNavItem.Calculate,
        BottomNavItem.Plans,
        BottomNavItem.Calendar,
        BottomNavItem.More
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.bottomNavBackground)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(
            color = palette.bottomNavBorder,
            thickness = 1.dp
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = when (item.route) {
                    NavRoutes.CALCULATE -> currentRoute == NavRoutes.CALCULATE || currentRoute == NavRoutes.CALCULATORS
                    NavRoutes.HOME -> currentRoute == NavRoutes.HOME
                    NavRoutes.PLANS -> currentRoute == NavRoutes.PLANS
                    NavRoutes.CALENDAR -> currentRoute == NavRoutes.CALENDAR
                    NavRoutes.MORE -> currentRoute == NavRoutes.MORE
                    else -> currentRoute == item.route
                }
                val itemTitle = stringResource(item.titleResId)
                val contentTint = if (isSelected) palette.primaryText else palette.secondaryText
                val pillBackground = if (isSelected) palette.bottomNavActivePill else Color.Transparent

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillBackground)
                        .testTag("bottom_nav_${item.route}")
                        .clickable(
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            onClick = { onNavigate(item.route) }
                        )
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (isSelected) item.activeIcon else item.inactiveIcon,
                        contentDescription = itemTitle,
                        tint = contentTint,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = itemTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentTint
                    )
                }
            }
        }
    }
}
