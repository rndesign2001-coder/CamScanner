package uz.kitobskaner.ui.settings

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.ui.components.findActivity
import uz.kitobskaner.ui.theme.GlassButton

/** Ilova qulfi: telefonning o'z PIN, naqsh yoki barmoq izi orqali ochiladi (ilova parolni o'zi saqlamaydi). */
object AppLock {
    val locked = MutableStateFlow(false)
    private var leftAt = 0L
    private var started = false

    private fun keyguard(c: Context) = c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    fun available(c: Context) = keyguard(c).isDeviceSecure

    @Suppress("DEPRECATION")
    fun intent(c: Context): Intent? = keyguard(c).createConfirmDeviceCredentialIntent(c.getString(R.string.app_name), c.getString(R.string.lock_unlock_text))

    fun onStart(c: Context) {
        val s = App.instance.settings.value
        // telefon qulfi o'chirib tashlangan bo'lsa, foydalanuvchi ilovadan ajralib qolmasin
        if (!s.appLock || !available(c)) { locked.value = false; started = true; return }
        if (!started || System.currentTimeMillis() - leftAt > s.lockAfterMin * 60_000L) if (!locked.value) locked.value = true
        started = true
    }

    fun onStop() { if (!locked.value) leftAt = System.currentTimeMillis() }

    fun unlock() { leftAt = System.currentTimeMillis(); locked.value = false }
}

@Composable
fun LockScreen() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) AppLock.unlock() }
    fun ask() { AppLock.intent(context)?.let { launcher.launch(it) } ?: AppLock.unlock() }
    LaunchedEffect(Unit) { ask() }
    BackHandler { context.findActivity()?.moveTaskToBack(true) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 1f)).clickable(remember { MutableInteractionSource() }, null) {}.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Image(painterResource(R.drawable.logo), null, Modifier.size(84.dp))
        Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleLarge)
        GlassButton(onClick = { ask() }) { Text(stringResource(R.string.lock_open)) }
    }
}
