package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.AuthProblem
import com.kua.miguel.mobdeve.s11.argamosakuamp.cloud.CloudProblem
import kotlinx.coroutines.launch

const val MIN_PASSWORD = 8

/** Words for what went wrong. They never say whether an address has an account, or which half was wrong. */
fun problemText(e: Exception): Int = when ((e as? AuthProblem)?.kind) {
    AuthProblem.Kind.OFFLINE -> R.string.error_offline
    AuthProblem.Kind.TOO_MANY -> R.string.error_too_many
    AuthProblem.Kind.NO_MATCH -> R.string.error_no_match
    AuthProblem.Kind.CANNOT_CREATE -> R.string.error_cannot_create
    AuthProblem.Kind.WEAK_PASSWORD -> R.string.error_weak
    AuthProblem.Kind.BAD_EMAIL -> R.string.error_email
    AuthProblem.Kind.LOG_IN_AGAIN -> R.string.error_log_in_again
    else -> if ((e as? CloudProblem)?.kind == CloudProblem.Kind.OFFLINE) R.string.error_offline else R.string.error_other
}

fun looksLikeEmail(s: String) = Patterns.EMAIL_ADDRESS.matcher(s.trim()).matches()

/** One job at a time, with its error. */
class Job1 {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<Int?>(null)
}

fun ViewModel.run1(job: Job1, then: () -> Unit = {}, block: suspend () -> Unit) {
    if (job.busy) return
    job.busy = true; job.error = null
    viewModelScope.launch {
        try {
            block()
            then()
        } catch (e: AuthProblem) {
            job.error = problemText(e)
        } catch (e: CloudProblem) {
            job.error = problemText(e)
        } finally {
            job.busy = false
        }
    }
}

class AuthVm(val graph: Graph) : ViewModel() {
    val job = Job1()
    fun logIn(email: String, password: String, remember: Boolean) = run1(job) { graph.logIn(email, password, remember) }
    fun signUp(email: String, password: String) = run1(job) { graph.signUp(email, password) }
    fun reset(email: String, then: () -> Unit) = run1(job, then) { graph.auth.sendReset(email.trim()) }
    fun without() = viewModelScope.launch { graph.useWithoutAccount() }
}

private enum class Page { LOGIN, SIGN_UP, FORGOT, SENT }

/** Logging in, signing up and resetting a password. [guest] when somebody already uses the app without an account. */
@Composable
fun AuthScreen(vm: AuthVm, guest: Boolean, startSignUp: Boolean = false, back: () -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf(if (startSignUp) Page.SIGN_UP else Page.LOGIN) }
    var email by rememberSaveable { mutableStateOf("") }
    fun open(p: Page) { page = p; vm.job.error = null }
    BackHandler(guest || page != Page.LOGIN) { if (page == Page.LOGIN) back() else open(Page.LOGIN) }
    when (page) {
        Page.LOGIN -> LogIn(vm, guest, email, { email = it }, back, { open(Page.SIGN_UP) }, { open(Page.FORGOT) })
        Page.SIGN_UP -> SignUp(vm, guest, email, { email = it }) { open(Page.LOGIN) }
        Page.FORGOT, Page.SENT -> Forgot(vm, page == Page.SENT, email, { email = it }, { open(Page.SENT) }, { open(Page.FORGOT) }) { open(Page.LOGIN) }
    }
}

private val art = listOf(
    R.drawable.art_milk, R.drawable.art_bananas, R.drawable.art_bread, R.drawable.art_oil, R.drawable.art_rice, R.drawable.art_mangoes, R.drawable.art_eggs, R.drawable.art_pasta,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogIn(vm: AuthVm, guest: Boolean, email: String, onEmail: (String) -> Unit, back: () -> Unit, onSignUp: () -> Unit, onForgot: () -> Unit) {
    val p = LocalPalette.current
    var password by remember { mutableStateOf("") }
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    val ready = looksLikeEmail(email) && password.isNotEmpty()
    fun go() { if (ready) vm.logIn(email, password, rememberMe) else vm.job.error = R.string.error_fill }
    Screen(header = { if (guest) BackBar(stringResource(R.string.log_in), back) }) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!guest) Column(Modifier.widthIn(max = 640.dp).clearAndSetSemantics { }) {
                for (row in art.chunked(4)) Row { for (a in row) androidx.compose.foundation.Image(painterResource(a), null, Modifier.weight(1f).aspectRatio(1f)) }
            }
            Column(Modifier.widthIn(max = 520.dp).padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
                Wordmark(44)
                Text(stringResource(if (guest) R.string.log_in_guest else R.string.log_in_lead), style = Type.lead, color = p.muted, modifier = Modifier.semantics { heading() })
                Field(stringResource(R.string.email), email, onEmail, hint = stringResource(R.string.email_hint), keyboard = KeyboardType.Email)
                Field(stringResource(R.string.password), password, { password = it }, secret = true, ime = ImeAction.Done, onDone = { go() }, error = vm.job.error?.let { stringResource(it) })
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TickRow(stringResource(R.string.remember_me), rememberMe, { rememberMe = it })
                    LinkBtn(stringResource(R.string.forgot), onForgot)
                }
                Btn(stringResource(R.string.log_in), { go() }, busy = vm.job.busy)
                if (!guest) Btn(stringResource(R.string.try_without), { vm.without() }, look = Look.SOFT)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Text(stringResource(R.string.new_here), color = p.muted)
                    LinkBtn(stringResource(R.string.sign_up), onSignUp)
                }
            }
        }
    }
}

@Composable
private fun SignUp(vm: AuthVm, guest: Boolean, email: String, onEmail: (String) -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    var password by remember { mutableStateOf("") }
    val okay = password.length >= MIN_PASSWORD
    val ready = looksLikeEmail(email) && okay
    fun go() { if (ready) vm.signUp(email, password) }
    Screen(header = { BackBar(stringResource(R.string.log_in), back) }) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(18.dp)) {
            Text(stringResource(R.string.make_account), style = Type.big, modifier = Modifier.semantics { heading() })
            Text(stringResource(if (guest) R.string.make_account_guest else R.string.make_account_lead), style = Type.lead, color = p.muted)
            Field(stringResource(R.string.email), email, onEmail, hint = stringResource(R.string.email_hint), keyboard = KeyboardType.Email)
            Field(
                stringResource(R.string.password), password, { password = it }, secret = true, ime = ImeAction.Done, onDone = { go() },
                error = vm.job.error?.let { stringResource(it) }, help = stringResource(if (okay) R.string.password_ok else R.string.password_rule, MIN_PASSWORD),
            )
            Btn(stringResource(R.string.sign_up), { go() }, enabled = ready, busy = vm.job.busy)
        }
    }
}

@Composable
private fun Forgot(vm: AuthVm, sent: Boolean, email: String, onEmail: (String) -> Unit, onSent: () -> Unit, again: () -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    fun go() { if (looksLikeEmail(email)) vm.reset(email, onSent) }
    Screen(header = { BackBar(stringResource(R.string.log_in), back) }) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp), Arrangement.spacedBy(20.dp)) {
            if (sent) Icon(painterResource(R.drawable.ic_mail), null, Modifier.size(56.dp), tint = p.link)
            Text(stringResource(if (sent) R.string.check_email else R.string.reset_title), style = Type.big, modifier = Modifier.semantics { heading() })
            Text(stringResource(if (sent) R.string.check_email_text else R.string.reset_text), style = Type.lead, color = p.muted)
            if (sent) {
                Btn(stringResource(R.string.back_to_login), back)
                Btn(stringResource(R.string.other_email), again, look = Look.SOFT)
            } else {
                Field(stringResource(R.string.email), email, onEmail, hint = stringResource(R.string.email_hint), keyboard = KeyboardType.Email, ime = ImeAction.Done, onDone = { go() }, error = vm.job.error?.let { stringResource(it) })
                Btn(stringResource(R.string.send_reset), { go() }, enabled = looksLikeEmail(email), busy = vm.job.busy)
            }
        }
    }
}
