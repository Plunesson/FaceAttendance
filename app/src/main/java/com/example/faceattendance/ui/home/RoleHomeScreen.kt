package com.example.faceattendance.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Class
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.data.repository.AuthRepository
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Error(val message: String) : HomeUiState
    data object SignedOut : HomeUiState
    data class Ready(val profile: UserProfile, val email: String) : HomeUiState
}

@HiltViewModel
class RoleHomeViewModel @Inject constructor(
    private val repository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = HomeUiState.Loading
        viewModelScope.launch {
            repository.currentProfile().fold(
                onSuccess = { profile ->
                    _state.value = if (profile == null) {
                        HomeUiState.SignedOut
                    } else {
                        HomeUiState.Ready(profile, repository.currentEmail.orEmpty())
                    }
                },
                onFailure = { _state.value = HomeUiState.Error(it.message ?: "Could not load your profile.") }
            )
        }
    }

    fun signOut() = repository.signOut()
}

private data class HomeTab(val label: String, val icon: ImageVector, val comingIn: String)

/** Role-dependent bottom navigation: Admin Register/Accounts, Teacher Classes/History, Student My Attendance/Profile. */
private fun tabsFor(role: Role): List<HomeTab> = when (role) {
    Role.ADMIN -> listOf(
        HomeTab("Register", Icons.Filled.PersonAdd, "Student face registration arrives in Batch 3."),
        HomeTab("Accounts", Icons.Filled.ManageAccounts, "Account management arrives in Batch 3.")
    )
    Role.TEACHER -> listOf(
        HomeTab("Classes", Icons.Filled.Class, "Classrooms and attendance sessions arrive in Batch 4."),
        HomeTab("History", Icons.Filled.History, "Attendance history arrives in Batch 5.")
    )
    Role.STUDENT -> listOf(
        HomeTab("My Attendance", Icons.Filled.EventAvailable, "Your marked/missed attendance arrives in Batch 5."),
        HomeTab("Profile", Icons.Filled.Person, "")
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleHomeScreen(
    role: Role,
    onSignedOut: () -> Unit,
    onChangePassword: () -> Unit,
    customContent: (@Composable (tabIndex: Int, modifier: Modifier) -> Unit)? = null,
    viewModel: RoleHomeViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tabs = tabsFor(role)
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(state) {
        if (state is HomeUiState.SignedOut) onSignedOut()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tabs[selected].label) },
                actions = {
                    IconButton(onClick = onChangePassword) {
                        Icon(Icons.Filled.Key, contentDescription = "Change password")
                    }
                    IconButton(onClick = {
                        viewModel.signOut()
                        onSignedOut()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(padding)
        when (val s = state) {
            HomeUiState.Loading, HomeUiState.SignedOut -> LoadingView(contentModifier)
            is HomeUiState.Error -> ErrorView(s.message, contentModifier, onRetry = viewModel::load)
            is HomeUiState.Ready -> {
                val tab = tabs[selected]
                if (role == Role.STUDENT && selected == 1) {
                    ProfileContent(s.profile, s.email, onChangePassword, contentModifier)
                } else if (customContent != null) {
                    customContent(selected, contentModifier)
                } else {
                    EmptyView(
                        icon = tab.icon,
                        title = "Welcome, ${s.profile.name.ifBlank { "there" }}",
                        subtitle = tab.comingIn,
                        modifier = contentModifier
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileContent(
    profile: UserProfile,
    email: String,
    onChangePassword: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ProfileRow("Name", profile.name.ifBlank { "—" })
                ProfileRow("Roll no", profile.rollNo ?: "—")
                ProfileRow("Email", email.ifBlank { "—" })
                ProfileRow("Role", profile.role.value.replaceFirstChar { it.uppercase() })
            }
        }
        OutlinedButton(onClick = onChangePassword, modifier = Modifier.fillMaxWidth()) {
            Text("Change password")
        }
    }
}

@Composable
private fun ProfileRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
