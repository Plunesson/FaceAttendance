package com.example.faceattendance.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.ui.admin.AdminTabContent
import com.example.faceattendance.ui.admin.ScanScreen
import com.example.faceattendance.ui.auth.ChangePasswordScreen
import com.example.faceattendance.ui.auth.LoginScreen
import com.example.faceattendance.ui.auth.SplashScreen
import com.example.faceattendance.ui.home.RoleHomeScreen
import com.example.faceattendance.ui.student.StudentTabContent
import com.example.faceattendance.ui.teacher.ClassDetailScreen
import com.example.faceattendance.ui.teacher.SessionDetailScreen
import com.example.faceattendance.ui.teacher.SessionScreen
import com.example.faceattendance.ui.teacher.TeacherTabContent

/** Clears the whole back stack and goes to [route]. */
private fun NavController.navigateClearingStack(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * Navigation graph: Splash -> (Login | ChangePassword | role home).
 * Admin: Register / Accounts tabs + live scan.
 * Teacher: Classes tab -> class detail -> live session; History tab -> session detail.
 * Student: My Attendance tab + Profile tab.
 */
@Composable
fun AppNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH,
        modifier = modifier.fillMaxSize()
    ) {
        composable(Routes.SPLASH) {
            SplashScreen(
                onSignedOut = { navController.navigateClearingStack(Routes.LOGIN) },
                onSignedIn = { profile -> navController.navigateClearingStack(Routes.startFor(profile)) }
            )
        }

        composable(Routes.LOGIN) {
            LoginScreen(
                onLoggedIn = { profile -> navController.navigateClearingStack(Routes.startFor(profile)) }
            )
        }

        composable(
            route = Routes.CHANGE_PASSWORD,
            arguments = listOf(
                navArgument("forced") {
                    type = NavType.BoolType
                    defaultValue = true
                }
            )
        ) { entry ->
            val forced = entry.arguments?.getBoolean("forced") ?: true
            ChangePasswordScreen(
                forced = forced,
                onDone = { profile ->
                    if (forced) {
                        navController.navigateClearingStack(Routes.homeFor(profile.role))
                    } else {
                        navController.popBackStack()
                    }
                },
                onExit = {
                    if (forced) navController.navigateClearingStack(Routes.LOGIN)
                    else navController.popBackStack()
                }
            )
        }

        composable(Routes.ADMIN_HOME) {
            RoleHomeScreen(
                role = Role.ADMIN,
                onSignedOut = { navController.navigateClearingStack(Routes.LOGIN) },
                onChangePassword = { navController.navigate(Routes.changePassword(forced = false)) },
                customContent = { index, contentModifier ->
                    AdminTabContent(
                        index = index,
                        modifier = contentModifier,
                        onScanNew = { name, rollNo -> navController.navigate(Routes.adminScanNew(name, rollNo)) },
                        onUpdateFace = { uid, name -> navController.navigate(Routes.adminScanUpdate(uid, name)) }
                    )
                }
            )
        }

        composable(Routes.TEACHER_HOME) {
            RoleHomeScreen(
                role = Role.TEACHER,
                onSignedOut = { navController.navigateClearingStack(Routes.LOGIN) },
                onChangePassword = { navController.navigate(Routes.changePassword(forced = false)) },
                customContent = { index, contentModifier ->
                    TeacherTabContent(
                        index = index,
                        modifier = contentModifier,
                        onOpenClass = { classId -> navController.navigate(Routes.teacherClass(classId)) },
                        onOpenSession = { sessionId -> navController.navigate(Routes.teacherHistoryDetail(sessionId)) }
                    )
                }
            )
        }

        composable(
            route = Routes.TEACHER_CLASS_DETAIL,
            arguments = listOf(navArgument("classId") { type = NavType.StringType })
        ) { entry ->
            val classId = entry.arguments?.getString("classId").orEmpty()
            ClassDetailScreen(
                onBack = { navController.popBackStack() },
                onStartSession = { sessionId ->
                    navController.navigate(Routes.teacherSession(classId, sessionId))
                }
            )
        }

        composable(
            route = Routes.TEACHER_SESSION,
            arguments = listOf(
                navArgument("classId") { type = NavType.StringType },
                navArgument("sessionId") { type = NavType.StringType }
            )
        ) {
            SessionScreen(onClose = { navController.popBackStack() })
        }

        composable(
            route = Routes.TEACHER_HISTORY_DETAIL,
            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
        ) {
            SessionDetailScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.STUDENT_HOME) {
            RoleHomeScreen(
                role = Role.STUDENT,
                onSignedOut = { navController.navigateClearingStack(Routes.LOGIN) },
                onChangePassword = { navController.navigate(Routes.changePassword(forced = false)) },
                customContent = { index, contentModifier ->
                    StudentTabContent(index = index, modifier = contentModifier)
                }
            )
        }

        composable(
            route = Routes.ADMIN_SCAN,
            arguments = listOf("mode", "name", "rollNo", "uid").map { argName ->
                navArgument(argName) {
                    type = NavType.StringType
                    defaultValue = ""
                }
            }
        ) {
            ScanScreen(onClose = { navController.popBackStack() })
        }
    }
}
