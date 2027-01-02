package com.example.privatevault.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.privatevault.data.VaultRepository
import java.io.File

/** Feed elapsedRealtime(), including time in deep sleep. A repeated stop cannot extend a session. */
internal class SessionTimeout {
    private var stoppedAt: Long? = null
    fun stop(now: Long) { if (stoppedAt == null) stoppedAt = now }
    fun elapsed(now: Long, delay: Long): Boolean {
        val start = stoppedAt ?: return false
        return now < start || now - start >= delay
    }
    fun start(now: Long, delay: Long): Boolean = elapsed(now, delay).also { stoppedAt = null }
}

// Activity results may arrive before ON_RESUME. No URI, password or destination is
// written to saved state. Removing the vault UI does not lose a pending operation.
internal class PendingSelection<T> {
    private var deliver: ((T) -> Unit)? = null
    private var cancel: (() -> Unit)? = null
    private var result: (() -> Unit)? = null

    fun begin(onCancel: () -> Unit, action: (T) -> Unit): Boolean {
        if (cancel != null) { onCancel(); return false }
        cancel = onCancel
        deliver = action
        return true
    }

    fun receive(value: T) {
        val action = deliver ?: return
        deliver = null
        result = { action(value) }
    }

    fun drain(unlocked: Boolean, resumed: Boolean) {
        if (!unlocked || !resumed) return
        val action = result ?: return
        result = null
        cancel = null
        action()
    }

    fun discard() {
        val cleanup = cancel
        deliver = null
        cancel = null
        result = null
        cleanup?.invoke()
    }
}

internal class VaultDocuments(
    private val context: Context,
    private val pending: PendingSelection<ActivityResult>,
    private val launch: (android.content.Intent) -> Unit
) {
    var wallpaper by mutableStateOf<Uri?>(null)
    var restore by mutableStateOf<Uri?>(null)

    fun <I, O> choose(contract: ActivityResultContract<I, O>, input: I,
                      cancel: () -> Unit = {}, done: (O) -> Unit) {
        if (!pending.begin(cancel) { result ->
                if (result.resultCode != android.app.Activity.RESULT_OK) cancel()
                else done(contract.parseResult(result.resultCode, result.data))
            }) return
        try {
            launch(contract.createIntent(context, input))
        } catch (_: RuntimeException) {
            pending.discard()
            android.widget.Toast.makeText(context, tr("Tidak bisa membuka pemilih file"), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun importFiles(repo: VaultRepository, destination: File) {
        if (Ops.running) { Ops.showProgress(); return }
        choose(PickDocsForMove(), arrayOf("*/*")) { uris ->
            if (destination.isDirectory) importInto(repo, destination, uris)
            else Ops.result = tr("Folder pilihan sudah berubah.")
        }
    }
}

internal val LocalDocuments = staticCompositionLocalOf<VaultDocuments?> { null }

@Composable
internal fun rememberVaultDocuments(locked: Boolean): VaultDocuments {
    val owner = LocalLifecycleOwner.current
    val ctx = LocalContext.current
    var resumed by remember { mutableStateOf(false) }
    var received by remember { mutableIntStateOf(0) }
    val selection = remember { PendingSelection<ActivityResult>() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        selection.receive(result)
        received++
    }
    val documents = remember { VaultDocuments(ctx, selection) { launcher.launch(it) } }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = owner.lifecycle.currentState == Lifecycle.State.RESUMED
            if (event == Lifecycle.Event.ON_DESTROY) selection.discard()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); selection.discard() }
    }
    LaunchedEffect(locked, resumed, received) {
        selection.drain(!locked, resumed && owner.lifecycle.currentState == Lifecycle.State.RESUMED)
    }
    return documents
}
