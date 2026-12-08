package com.example.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import com.example.core.model.FinoraRoutes
import com.example.ui.components.UnsavedChangesConfirmDialog

/**
 * Coordinates unsaved form edits with global shell navigation (Overview, Bottom Nav, Rail, Deep Links)
 * so users are always prompted before discarding in-progress financial entries.
 */
@Stable
class FinoraUnsavedChangesController {
    var hasUnsavedChanges: Boolean by mutableStateOf(false)
        private set

    var dialogTitle: String by mutableStateOf("Discard Unsaved Changes?")
        private set

    var dialogMessage: String by mutableStateOf("You have unsaved details on this form. Leaving now will discard them.")
        private set

    private var activeOwnerKey: String? = null
    private var pendingNavigationAction: (() -> Unit)? by mutableStateOf(null)

    val isDiscardDialogVisible: Boolean
        get() = pendingNavigationAction != null

    fun updateFormState(
        ownerKey: String,
        dirty: Boolean,
        title: String,
        message: String
    ) {
        if (dirty) {
            activeOwnerKey = ownerKey
            hasUnsavedChanges = true
            dialogTitle = title
            dialogMessage = message
        } else if (activeOwnerKey == ownerKey) {
            hasUnsavedChanges = false
        }
    }

    fun clearOwner(ownerKey: String) {
        if (activeOwnerKey == ownerKey) {
            activeOwnerKey = null
            hasUnsavedChanges = false
            pendingNavigationAction = null
        }
    }

    /**
     * Runs [onProceed] immediately if no form is dirty, or opens a discard confirmation dialog
     * that executes [onProceed] only when the user confirms Discard.
     */
    fun requestNavigation(onProceed: () -> Unit) {
        if (!hasUnsavedChanges) {
            onProceed()
        } else {
            pendingNavigationAction = onProceed
        }
    }

    fun confirmDiscard() {
        val action = pendingNavigationAction
        pendingNavigationAction = null
        hasUnsavedChanges = false
        activeOwnerKey = null
        action?.invoke()
    }

    fun keepEditing() {
        pendingNavigationAction = null
    }
}

val LocalUnsavedChangesController = compositionLocalOf<FinoraUnsavedChangesController?> { null }

/**
 * Registers a form screen's dirty state with the shell-level [FinoraUnsavedChangesController].
 * Automatically clears registration when the screen leaves composition.
 */
@Composable
fun RegisterUnsavedChangesGuard(
    ownerKey: String,
    hasUnsavedChanges: Boolean,
    title: String,
    message: String
) {
    val controller = LocalUnsavedChangesController.current ?: return
    LaunchedEffect(controller, ownerKey, hasUnsavedChanges, title, message) {
        controller.updateFormState(
            ownerKey = ownerKey,
            dirty = hasUnsavedChanges,
            title = title,
            message = message
        )
    }
    DisposableEffect(controller, ownerKey) {
        onDispose {
            controller.clearOwner(ownerKey)
        }
    }
}

@Composable
fun UnsavedChangesShellDialogHost(controller: FinoraUnsavedChangesController) {
    if (controller.isDiscardDialogVisible) {
        UnsavedChangesConfirmDialog(
            title = controller.dialogTitle,
            message = controller.dialogMessage,
            onKeepEditing = { controller.keepEditing() },
            onDiscard = { controller.confirmDiscard() }
        )
    }
}

/**
 * Deterministic, testable global navigation resolver for FINORA's primary tabs and Overview dashboard.
 * Fixes the trapped-subpage bug where `saveState/restoreState` on `startDestinationId` caused tapping
 * Overview from subpages (Add Expense, Reports, Settings, Khata Ledger, etc.) to do nothing or restore
 * the nested subpage.
 */
object FinoraShellNavigation {

    /**
     * Navigates directly to the Overview dashboard from any route or nested branch, clearing
     * intermediate screens cleanly without creating duplicate Overview entries.
     */
    fun navigateToOverview(navController: NavHostController) {
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (currentRoute == FinoraRoutes.PERSONAL_OVERVIEW) return

        val poppedToExistingOverview = navController.popBackStack(
            route = FinoraRoutes.PERSONAL_OVERVIEW,
            inclusive = false
        )
        if (!poppedToExistingOverview) {
            navController.navigate(FinoraRoutes.PERSONAL_OVERVIEW) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
                restoreState = false
            }
        }
    }

    /**
     * Switches to any primary shell tab (`PERSONAL_OVERVIEW`, `PERSONAL_TRANSACTIONS`, `KHATA_OVERVIEW`,
     * `AI_ASSISTANT`, `MORE_DIRECTORY`) cleanly, resetting nested subpages so primary tabs are never trapped.
     */
    fun navigateToPrimaryTab(navController: NavHostController, targetRoute: String) {
        if (targetRoute == FinoraRoutes.PERSONAL_OVERVIEW) {
            navigateToOverview(navController)
            return
        }
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (currentRoute == targetRoute) return

        navController.navigate(targetRoute) {
            popUpTo(FinoraRoutes.PERSONAL_OVERVIEW) {
                inclusive = false
                saveState = false
            }
            launchSingleTop = true
            restoreState = false
        }
    }
}
