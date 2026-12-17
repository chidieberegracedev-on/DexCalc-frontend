package com.example.money.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.HomeRedesignPalette
import com.example.ui.theme.homeRedesignPalette

@Immutable
data class MoneyPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val secondarySurface: Color,
    val tertiarySurface: Color,
    val navBackground: Color,
    val navActivePill: Color,
    val navBorder: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val divider: Color,
    val rowDivider: Color,
    val ringTrack: Color,
    val positiveAccent: Color,
    val destructiveAccent: Color,
    val primaryAction: Color,
    val onPrimaryAction: Color
) {
    companion object {
        fun fromDexTheme(isDark: Boolean): MoneyPalette {
            val base: HomeRedesignPalette = homeRedesignPalette(isDark)
            return MoneyPalette(
                isDark = isDark,
                background = base.background,
                surface = base.surface,
                secondarySurface = base.secondarySurface,
                tertiarySurface = base.tertiarySurface,
                navBackground = base.bottomNavBackground,
                navActivePill = base.bottomNavActivePill,
                navBorder = base.bottomNavBorder,
                primaryText = base.primaryText,
                secondaryText = base.secondaryText,
                divider = base.divider,
                rowDivider = base.rowDivider,
                ringTrack = base.ringTrack,
                positiveAccent = base.positiveAccent,
                destructiveAccent = if (isDark) Color(0xFFFF6B6B) else Color(0xFFD93025),
                primaryAction = base.primaryAction,
                onPrimaryAction = base.onPrimaryAction
            )
        }
    }
}

object MoneyIcons {
    val allCategoryIconKeys: List<String> = listOf(
        "food", "car", "bolt", "bag", "heart", "star", "case", "gift", "coin",
        "home", "cart", "cup", "plane", "book", "phone", "shirt", "paw", "music",
        "gamepad", "wrench", "dumb", "bus", "bank", "piggy", "film", "drop", "tv"
    )

    val goalIconKeys: List<String> = listOf(
        "plane", "bank", "phone", "car", "home", "gift", "book", "shirt", "heart"
    )

    fun resolve(key: String?): ImageVector = when (key?.lowercase()) {
        "wallet" -> Icons.Outlined.AccountBalanceWallet
        "home" -> Icons.Outlined.Home
        "list" -> Icons.AutoMirrored.Outlined.ListAlt
        "plus" -> Icons.Outlined.Add
        "bars" -> Icons.Outlined.BarChart
        "grid" -> Icons.Outlined.GridView
        "set", "settings" -> Icons.Outlined.Tune
        "dl", "download" -> Icons.Outlined.Download
        "search" -> Icons.Outlined.Search
        "del", "backspace" -> Icons.Outlined.Backspace
        "food" -> Icons.Outlined.Restaurant
        "car" -> Icons.Outlined.DirectionsCar
        "bolt" -> Icons.Outlined.Bolt
        "bag" -> Icons.Outlined.ShoppingBag
        "heart" -> Icons.Outlined.FavoriteBorder
        "star" -> Icons.Outlined.StarBorder
        "case" -> Icons.Outlined.WorkOutline
        "gift" -> Icons.Outlined.CardGiftcard
        "coin" -> Icons.Outlined.MonetizationOn
        "cart" -> Icons.Outlined.ShoppingCart
        "cup" -> Icons.Outlined.LocalCafe
        "plane" -> Icons.Outlined.Flight
        "book" -> Icons.Outlined.MenuBook
        "phone" -> Icons.Outlined.Smartphone
        "shirt" -> Icons.Outlined.Checkroom
        "paw" -> Icons.Outlined.Pets
        "music" -> Icons.Outlined.MusicNote
        "gamepad" -> Icons.Outlined.SportsEsports
        "wrench" -> Icons.Outlined.Build
        "dumb" -> Icons.Outlined.FitnessCenter
        "bus" -> Icons.Outlined.DirectionsBus
        "bank" -> Icons.Outlined.AccountBalance
        "piggy" -> Icons.Outlined.Savings
        "film" -> Icons.Outlined.Movie
        "drop" -> Icons.Outlined.WaterDrop
        "tv" -> Icons.Outlined.Tv
        else -> Icons.Outlined.MonetizationOn
    }

    fun labelFor(key: String?): String = when (key?.lowercase()) {
        "food" -> "Food"
        "car" -> "Car"
        "bolt" -> "Utilities"
        "bag" -> "Shopping"
        "heart" -> "Health"
        "star" -> "Star"
        "case" -> "Business"
        "gift" -> "Gift"
        "coin" -> "Money"
        "home" -> "Home"
        "cart" -> "Groceries"
        "cup" -> "Coffee"
        "plane" -> "Travel"
        "book" -> "Education"
        "phone" -> "Mobile"
        "shirt" -> "Clothing"
        "paw" -> "Pets"
        "music" -> "Music"
        "gamepad" -> "Gaming"
        "wrench" -> "Tools"
        "dumb" -> "Fitness"
        "bus" -> "Transit"
        "bank" -> "Bank"
        "piggy" -> "Savings"
        "film" -> "Media"
        "drop" -> "Water"
        "tv" -> "Streaming"
        else -> "Category"
    }
}
