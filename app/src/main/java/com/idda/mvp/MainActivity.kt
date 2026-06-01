package com.idda.mvp

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.idda.mvp.alarm.AlarmReceiver
import com.idda.mvp.alarm.AlarmScheduler
import com.idda.mvp.data.MetricsStore
import com.idda.mvp.model.ActionType
import com.idda.mvp.model.DelayOption
import com.idda.mvp.model.delayOptions
import java.io.File
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IddaApp(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    companion object {
        const val EXTRA_SCREEN = "extra_screen"
        const val SCREEN_ALARM = "alarm"
    }
}

private sealed interface Screen {
    data object Permission : Screen
    data object Onboarding : Screen
    data object Home : Screen
    data class TimeSelect(val action: ActionType) : Screen
    data class Reserved(val option: DelayOption) : Screen
    data class Alarm(val action: ActionType) : Screen
    data object Delay : Screen
    data class ObjectSelect(val action: ActionType) : Screen
    data class Camera(val action: ActionType, val objectName: String) : Screen
    data class Retry(val action: ActionType) : Screen
    data object Complete : Screen
}

@Composable
private fun IddaApp(startIntent: Intent) {
    val context = LocalContext.current
    val metricsStore = remember { MetricsStore(context) }
    val alarmScheduler = remember { AlarmScheduler(context) }
    val startAction = startIntent.getStringExtra(AlarmScheduler.EXTRA_ACTION)
        ?.let { runCatching { ActionType.valueOf(it) }.getOrNull() }
        ?: ActionType.Wash
    val fromAlarm = startIntent.getStringExtra(MainActivity.EXTRA_SCREEN) == MainActivity.SCREEN_ALARM

    var permissionRefresh by remember { mutableIntStateOf(0) }
    val hasNeededPermissions = remember(permissionRefresh) {
        hasCameraPermission(context) &&
            hasNotificationPermission(context) &&
            alarmScheduler.canScheduleExactAlarms()
    }
    var screen by remember {
        mutableStateOf<Screen>(
            when {
                fromAlarm -> Screen.Alarm(startAction)
                !hasNeededPermissions -> Screen.Permission
                !metricsStore.isOnboarded() -> Screen.Onboarding
                else -> Screen.Home
            },
        )
    }

    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Color(0xFF111111),
            onPrimary = Color.White,
            background = Color.White,
            surface = Color.White,
        ),
    ) {
        Surface(Modifier.fillMaxSize(), color = Color.White) {
            when (val current = screen) {
                Screen.Permission -> PermissionScreen(
                    onGranted = {
                        permissionRefresh++
                        screen = if (metricsStore.isOnboarded()) Screen.Home else Screen.Onboarding
                    },
                )
                Screen.Onboarding -> OnboardingScreen {
                    metricsStore.setOnboarded(it)
                    screen = Screen.Home
                }
                Screen.Home -> HomeScreen(metricsStore.selectedActions()) {
                    screen = Screen.TimeSelect(it)
                }
                is Screen.TimeSelect -> TimeSelectScreen(current.action) { option ->
                    metricsStore.recordReservation(current.action)
                    alarmScheduler.schedule(current.action, option.minutes)
                    screen = Screen.Reserved(option)
                }
                is Screen.Reserved -> ReservedScreen(current.option) {
                    screen = Screen.Home
                }
                is Screen.Alarm -> AlarmScreen(
                    action = current.action,
                    onAuth = { screen = Screen.ObjectSelect(current.action) },
                    onDelay = {
                        metricsStore.recordDelay()
                        screen = Screen.Delay
                    },
                )
                Screen.Delay -> DelayScreen {
                    cancelAlarmNotification(context)
                    screen = Screen.Home
                }
                is Screen.ObjectSelect -> ObjectSelectScreen(current.action) { objectName ->
                    screen = Screen.Camera(current.action, objectName)
                }
                is Screen.Camera -> CameraScreen(
                    action = current.action,
                    objectName = current.objectName,
                    onBackToObjects = { screen = Screen.ObjectSelect(current.action) },
                    onSuccess = {
                        metricsStore.recordAuthSuccess()
                        cancelAlarmNotification(context)
                        screen = Screen.Complete
                    },
                    onFailure = { screen = Screen.Retry(current.action) },
                )
                is Screen.Retry -> RetryScreen(
                    onRetry = { screen = Screen.ObjectSelect(current.action) },
                    onDelay = {
                        metricsStore.recordDelay()
                        cancelAlarmNotification(context)
                        screen = Screen.Home
                    },
                )
                Screen.Complete -> CompleteScreen {
                    screen = Screen.Home
                }
            }
        }
    }
}

@Composable
private fun PermissionScreen(onGranted: () -> Unit) {
    val context = LocalContext.current
    val permissions = buildList {
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
        }
        onGranted()
    }

    BasicScreen(
        title = "알림이 필요해요",
        description = "예약한 시간을 알려드릴게요.",
        bottom = {
            PrimaryButton("권한 허용") {
                permissionLauncher.launch(permissions)
            }
        },
    )
}

@Composable
private fun OnboardingScreen(onStart: (Set<ActionType>) -> Unit) {
    var selected by remember { mutableStateOf(setOf<ActionType>()) }
    BasicScreen(
        title = "요즘 가장 자주 미루는 건?",
        bottom = {
            PrimaryButton("시작하기", enabled = selected.isNotEmpty()) {
                onStart(selected)
            }
        },
    ) {
        ActionType.entries.forEach { action ->
            SelectableRow(
                text = action.label,
                selected = action in selected,
                onClick = {
                    selected = if (action in selected) selected - action else selected + action
                },
            )
        }
    }
}

@Composable
private fun HomeScreen(actions: List<ActionType>, onAction: (ActionType) -> Unit) {
    BasicScreen(title = "오늘은 뭘 미루고 있어?") {
        actions.forEach { action ->
            BigChoiceButton(action.label) { onAction(action) }
        }
    }
}

@Composable
private fun TimeSelectScreen(action: ActionType, onSelected: (DelayOption) -> Unit) {
    BasicScreen(title = "언제 다시 할까?") {
        delayOptions.forEach { option ->
            BigChoiceButton(option.label) { onSelected(option) }
        }
    }
}

@Composable
private fun ReservedScreen(option: DelayOption, onDone: () -> Unit) {
    BasicScreen(
        title = "${option.label} 뒤에 알려줄게",
        bottom = { PrimaryButton("확인", onClick = onDone) },
    )
}

@Composable
private fun AlarmScreen(action: ActionType, onAuth: () -> Unit, onDelay: () -> Unit) {
    BasicScreen(
        title = action.alarmTitle,
        description = "알림을 끄려면 인증이 필요해",
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("인증하기", onClick = onAuth)
                SecondaryButton("나중에 하기", onClick = onDelay)
            }
        },
    )
}

@Composable
private fun DelayScreen(onDone: () -> Unit) {
    var count by remember { mutableIntStateOf(3) }
    LaunchedEffect(Unit) {
        while (count > 1) {
            delay(1_000)
            count--
        }
        delay(1_000)
        onDone()
    }
    BasicScreen(title = "정말 나중에 할까?") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(count.toString(), fontSize = 80.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ObjectSelectScreen(action: ActionType, onSelected: (String) -> Unit) {
    BasicScreen(title = "무엇을 찍을까?") {
        action.objects.forEach { objectName ->
            BigChoiceButton(objectName) { onSelected(objectName) }
        }
    }
}

@Composable
private fun CameraScreen(
    action: ActionType,
    objectName: String,
    onBackToObjects: () -> Unit,
    onSuccess: () -> Unit,
    onFailure: () -> Unit,
) {
    val context = LocalContext.current
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) onSuccess() else onFailure()
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createPhotoUri(context)
            cameraLauncher.launch(uri)
        }
    }

    BasicScreen(
        title = "${objectName}을 찍어줘",
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("다른 인증물 선택", onClick = onBackToObjects)
                PrimaryButton("촬영") {
                    if (hasCameraPermission(context)) {
                        val uri = createPhotoUri(context)
                        cameraLauncher.launch(uri)
                    } else {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
            }
        },
    ) {
        Text("${action.label} 인증", color = Color(0xFF777777), fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Text("정확한 판정보다 움직임을 확인해요.", color = Color(0xFF999999), fontSize = 15.sp)
    }
}

@Composable
private fun RetryScreen(onRetry: () -> Unit, onDelay: () -> Unit) {
    BasicScreen(
        title = "다시 한 번 찍어줘",
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("다시 찍기", onClick = onRetry)
                SecondaryButton("다른 인증물 선택", onClick = onRetry)
                SecondaryButton("나중에 하기", onClick = onDelay)
            }
        },
    )
}

@Composable
private fun CompleteScreen(onClose: () -> Unit) {
    val message = remember {
        listOf("여기까지 왔네", "시작은 했네", "생각보다 멀리 왔어", "불씨는 붙었네", "일단 마주했네").random()
    }
    BasicScreen(
        title = message,
        bottom = { PrimaryButton("닫기", onClick = onClose) },
    )
}

@Composable
private fun BasicScreen(
    title: String,
    description: String? = null,
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp)
        if (description != null) {
            Spacer(Modifier.height(12.dp))
            Text(description, fontSize = 18.sp, color = Color(0xFF777777), lineHeight = 26.sp)
        }
        Spacer(Modifier.height(36.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            content()
        }
        Spacer(Modifier.weight(1f))
        if (bottom != null) {
            bottom()
        }
    }
}

@Composable
private fun SelectableRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Color(0xFFF2F4F6) else Color.White,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
        ) {
            Text(text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Checkbox(checked = selected, onCheckedChange = { onClick() })
        }
    }
}

@Composable
private fun BigChoiceButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2F4F6), contentColor = Color(0xFF111111)),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(vertical = 18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(vertical = 18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
    }
}

private fun hasCameraPermission(context: android.content.Context): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
}

private fun hasNotificationPermission(context: android.content.Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun createPhotoUri(context: android.content.Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File.createTempFile("idda_", ".jpg", dir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun cancelAlarmNotification(context: android.content.Context) {
    context.getSystemService(NotificationManager::class.java).cancel(AlarmReceiver.NOTIFICATION_ID)
}
