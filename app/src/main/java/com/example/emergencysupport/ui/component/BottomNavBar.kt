package com.example.emergencysupport.ui.component

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.emergencysupport.ui.navigation.Screen
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.TextOnDark

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem(Screen.Home.route, "Головна", Icons.Default.Home),
    NavItem(Screen.AiAssistant.route, "Асистент", Icons.Default.Psychology),
    NavItem(Screen.Route.route, "Маршрут", Icons.Default.Map),
    NavItem(Screen.Mesh.route, "Mesh", Icons.Default.Hub),
    NavItem(Screen.Profile.route, "Профіль", Icons.Default.Person)
)

/** Нижня навігація для телефонів. */
@Composable
fun BottomNavBar(currentRoute: String?, onNavigate: (String) -> Unit) {
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = MidnightNavy,
        selectedTextColor = SafeMint,
        indicatorColor = SafeMint,
        unselectedIconColor = TextOnDark.copy(alpha = 0.7f),
        unselectedTextColor = TextOnDark.copy(alpha = 0.7f)
    )
    NavigationBar(containerColor = DeepOcean, modifier = Modifier.testTag("nav_bottom")) {
        navItems.forEach { item ->
            NavigationBarItem(
                selected = currentRoute == item.route,
                onClick = { onNavigate(item.route) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = colors,
                modifier = Modifier.testTag("nav_${item.route}")
            )
        }
    }
}

/** Бічна навігація для планшетів і альбомної орієнтації. */
@Composable
fun SideNavRail(currentRoute: String?, onNavigate: (String) -> Unit) {
    val colors = NavigationRailItemDefaults.colors(
        selectedIconColor = MidnightNavy,
        selectedTextColor = SafeMint,
        indicatorColor = SafeMint,
        unselectedIconColor = TextOnDark.copy(alpha = 0.7f),
        unselectedTextColor = TextOnDark.copy(alpha = 0.7f)
    )
    NavigationRail(
        containerColor = DeepOcean,
        modifier = Modifier.testTag("nav_rail"),
        header = { Icon(Icons.Default.Shield, contentDescription = "Emergency Support", tint = com.example.emergencysupport.ui.theme.EmergencyRed) }
    ) {
        // На низьких екранах (телефон в альбомній орієнтації) пункти прокручуються, а не налазять один на одного.
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
        ) {
        navItems.forEach { item ->
            NavigationRailItem(
                selected = currentRoute == item.route,
                onClick = { onNavigate(item.route) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1) },
                colors = colors,
                modifier = Modifier.testTag("nav_${item.route}")
            )
        }
        }
    }
}
