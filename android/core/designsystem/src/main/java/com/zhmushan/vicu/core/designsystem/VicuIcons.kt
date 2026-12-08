package com.zhmushan.vicu.core.designsystem

import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.Activity
import com.composables.icons.lucide.ArrowDownRight
import com.composables.icons.lucide.ArrowRight
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.ArrowUpDown
import com.composables.icons.lucide.ArrowUpRight
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Briefcase
import com.composables.icons.lucide.Building2
import com.composables.icons.lucide.ChartBar
import com.composables.icons.lucide.ChartCandlestick
import com.composables.icons.lucide.ChartLine
import com.composables.icons.lucide.ChartSpline
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleMinus
import com.composables.icons.lucide.CirclePlus
import com.composables.icons.lucide.CircleX
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.CloudOff
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Database
import com.composables.icons.lucide.Delete
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Flame
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.GripVertical
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.History
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.KeyRound
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.ListFilter
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.LogIn
import com.composables.icons.lucide.LogOut
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Monitor
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Newspaper
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.ReceiptText
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.ShieldAlert
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.SlidersHorizontal
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Sun
import com.composables.icons.lucide.SunMoon
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.Thermometer
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.TrendingDown
import com.composables.icons.lucide.TrendingUp
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.User
import com.composables.icons.lucide.Wallet
import com.composables.icons.lucide.Wifi
import com.composables.icons.lucide.WifiOff
import com.composables.icons.lucide.X

/**
 * Centralized Lucide icon registry aligned with iOS `DesignSystem/AppIcon.swift`.
 */
object VicuIcons {
    object Tab {
        val Home: ImageVector = Lucide.House
        val Markets: ImageVector = Lucide.ChartLine
        val Orders: ImageVector = Lucide.ReceiptText
        val More: ImageVector = Lucide.LayoutGrid
    }

    object Account {
        val Wallet: ImageVector = Lucide.Wallet
        val Briefcase: ImageVector = Lucide.Briefcase
        val BuyingPower: ImageVector = Lucide.ArrowUpRight
        val Shield: ImageVector = Lucide.ShieldCheck
        val ShieldAlert: ImageVector = Lucide.ShieldAlert
        val Lock: ImageVector = Lucide.Lock
        val Key: ImageVector = Lucide.KeyRound
        val Cloud: ImageVector = Lucide.Cloud
        val CloudOff: ImageVector = Lucide.CloudOff
        val Offline: ImageVector = Lucide.WifiOff
        val Database: ImageVector = Lucide.Database
        val User: ImageVector = Lucide.User
        val Activity: ImageVector = Lucide.Activity
    }

    object Action {
        val Close: ImageVector = Lucide.X
        val Check: ImageVector = Lucide.Check
        val Refresh: ImageVector = Lucide.RefreshCw
        val Eye: ImageVector = Lucide.Eye
        val EyeOff: ImageVector = Lucide.EyeOff
        val ChevronRight: ImageVector = Lucide.ChevronRight
        val ChevronLeft: ImageVector = Lucide.ChevronLeft
        val ChevronDown: ImageVector = Lucide.ChevronDown
        val ChevronUp: ImageVector = Lucide.ChevronUp
        val LogOut: ImageVector = Lucide.LogOut
        val LogIn: ImageVector = Lucide.LogIn
        val Trash: ImageVector = Lucide.Trash2
        val ExternalLink: ImageVector = Lucide.ExternalLink
        val Copy: ImageVector = Lucide.Copy
        val Search: ImageVector = Lucide.Search
        val Plus: ImageVector = Lucide.Plus
        val Minus: ImageVector = Lucide.Minus
        val CirclePlus: ImageVector = Lucide.CirclePlus
        val CircleMinus: ImageVector = Lucide.CircleMinus
        val CircleX: ImageVector = Lucide.CircleX
        val Backspace: ImageVector = Lucide.Delete
        val Edit: ImageVector = Lucide.Pencil
        val More: ImageVector = Lucide.Ellipsis
        val Sort: ImageVector = Lucide.ArrowUpDown
        val Filter: ImageVector = Lucide.ListFilter
        val Sliders: ImageVector = Lucide.SlidersHorizontal
        val MoveTop: ImageVector = Lucide.ArrowUp
        val DragHandle: ImageVector = Lucide.GripVertical
        val Heart: ImageVector = Lucide.Heart
        val Star: ImageVector = Lucide.Star
        val Share: ImageVector = Lucide.Share2
        val History: ImageVector = Lucide.History
        val Newspaper: ImageVector = Lucide.Newspaper
        val ArrowUpRight: ImageVector = Lucide.ArrowUpRight
        val ArrowDownRight: ImageVector = Lucide.ArrowDownRight
        val ArrowRight: ImageVector = Lucide.ArrowRight
        val Tag: ImageVector = Lucide.Tag
        val Reset: ImageVector = Lucide.RotateCcw
        val Wifi: ImageVector = Lucide.Wifi
    }

    object Settings {
        val Appearance: ImageVector = Lucide.SunMoon
        val Light: ImageVector = Lucide.Sun
        val Dark: ImageVector = Lucide.Moon
        val System: ImageVector = Lucide.Monitor
        val Language: ImageVector = Lucide.Globe
        val Settings: ImageVector = Lucide.Settings
        val Notifications: ImageVector = Lucide.Bell
        val Info: ImageVector = Lucide.Info
    }

    object State {
        val Warning: ImageVector = Lucide.TriangleAlert
        val Error: ImageVector = Lucide.CircleAlert
        val Success: ImageVector = Lucide.CircleCheck
        val Empty: ImageVector = Lucide.Inbox
        val Sparkles: ImageVector = Lucide.Sparkles
        val TrendingUp: ImageVector = Lucide.TrendingUp
        val TrendingDown: ImageVector = Lucide.TrendingDown
        val LineChart: ImageVector = Lucide.ChartSpline
        val Candlestick: ImageVector = Lucide.ChartCandlestick
        val ChartBar: ImageVector = Lucide.ChartBar
        val Clock: ImageVector = Lucide.Clock
        val Building: ImageVector = Lucide.Building2
        val Layers: ImageVector = Lucide.Layers
        val Flame: ImageVector = Lucide.Flame
        val Thermometer: ImageVector = Lucide.Thermometer
    }
}
