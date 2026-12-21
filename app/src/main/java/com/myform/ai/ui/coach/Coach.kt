package com.myform.ai.ui.coach

import com.myform.ai.domain.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.data.local.AiConversationEntity
import com.myform.ai.data.local.AiMessageEntity
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.MessageSource
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.service.CoachAnswer
import com.myform.ai.service.CoachService
import com.myform.ai.service.ProgramDraft
import com.myform.ai.service.ProgramService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import com.myform.ai.ui.workout.weekdayName
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

private val SUGGESTIONS = listOf(
    tr("What should I train today?", "إيش أتمرّن اليوم؟"),
    tr("What weight should I use today?", "أي وزن أستخدم اليوم؟"),
    tr("Analyze my last four weeks of progress.", "حلّل تقدّمي في آخر أربعة أسابيع."),
    tr("Should I increase my calories?", "هل أزيد سعراتي؟"),
    tr("Am I gaining too much fat?", "هل أكسب دهونًا أكثر من اللازم؟"),
    tr("Why am I not increasing my bench press?", "ليش ما يزيد وزني في البنش برس؟"),
    tr("How do I do a Romanian deadlift correctly?", "كيف أؤدي الرفعة الرومانية بشكل صحيح؟"),
)

data class DraftView(val draft: ProgramDraft.Ready, val names: Map<String, String>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CoachViewModel @Inject constructor(
    private val coach: CoachService,
    private val programs: ProgramService,
    private val exercises: ExerciseDao,
    settings: SettingsRepository,
) : BaseViewModel() {
    val conversations: StateFlow<List<AiConversationEntity>> = coach.conversations.state(emptyList())
    val currentId = MutableStateFlow<String?>(null)
    val messages: StateFlow<List<AiMessageEntity>> = currentId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else coach.messages(id) }.state(emptyList())
    val sending = MutableStateFlow(false)
    val aiConfigured = MutableStateFlow(false)
    val sharesData: StateFlow<Boolean> = settings.settings.map { it.aiShareData }.state(false)
    val draft = MutableStateFlow<DraftView?>(null)

    init {
        launchSafe {
            aiConfigured.value = coach.aiAvailable()
            if (currentId.value == null) currentId.value = coach.latestConversationId()
        }
    }

    fun refreshAvailability() = launchSafe { aiConfigured.value = coach.aiAvailable() }

    fun send(text: String) {
        if (text.isBlank() || sending.value) return
        sending.value = true
        launchSafe {
            try {
                val id = currentId.value ?: coach.newConversation().also { currentId.value = it }
                when (val a = coach.ask(id, text)) {
                    is CoachAnswer.Offline -> say(a.reason)
                    is CoachAnswer.Ai -> Unit
                }
            } finally {
                sending.value = false
            }
        }
    }

    fun newChat() { currentId.value = null }
    fun open(id: String) { currentId.value = id }
    fun delete(id: String) = launchSafe {
        coach.deleteConversation(id)
        if (currentId.value == id) currentId.value = null
    }

    fun draftProgram(request: String) = launchSafe(showBusy = true) {
        when (val d = coach.draftProgram(request)) {
            is ProgramDraft.Ready -> {
                val ids = d.template.days.flatMap { day -> day.slots.map { it.exerciseId } }.distinct()
                draft.value = DraftView(d, exercises.getByIds(ids).associate { it.id to it.name })
            }
            is ProgramDraft.Failed -> say(d.message)
        }
    }

    fun accept() = launchSafe {
        val d = draft.value ?: return@launchSafe
        coach.acceptProgram(d.draft)
        draft.value = null
        say(tr("New program saved and activated. Your previous program and all workout history are kept.", "حُفظ البرنامج الجديد وفُعّل. برنامجك السابق وكل سجلّ تمارينك محفوظان."))
    }

    fun standardProgram() = launchSafe { programs.createDefaultProgram(); say(tr("Standard Upper/Lower program created from your profile", "أُنشئ برنامج علوي/سفلي قياسي من ملفك الشخصي")) }
}

@Composable
fun CoachScreen(nav: NavController, vm: CoachViewModel = hiltViewModel()) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val ai by vm.aiConfigured.collectAsStateWithLifecycle()
    val shares by vm.sharesData.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var input by rememberSaveable { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var programRequest by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { vm.refreshAvailability() }
    LaunchedEffect(messages.size, sending) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size + 1) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(tr("AI Coach", "المدرب الذكي")) {
                IconButton(onClick = { showHistory = true }) { Icon(Icons.Default.History, tr("Conversations", "المحادثات")) }
                IconButton(onClick = vm::newChat) { Icon(Icons.Default.Add, tr("New chat", "محادثة جديدة")) }
                IconButton(onClick = { nav.navigate(R0.SET_AI) }) { Icon(Icons.Default.Settings, tr("AI settings", "إعدادات الذكاء الاصطناعي")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    if (!ai) InfoNote(tr("Offline coach: answers come from your own data and built-in rules on this phone. Connect an AI backend in AI settings for open-ended answers and AI-built programs.", "المدرب دون اتصال: الإجابات من بياناتك وقواعد مدمجة على هذا الجوال. اربط خادم الذكاء الاصطناعي من الإعدادات لإجابات مفتوحة وبرامج يبنيها الذكاء الاصطناعي."))
                    else if (!shares) InfoNote(tr("The AI only sees your questions. Allow sharing your fitness summary in AI settings for personalised answers.", "الذكاء الاصطناعي يرى أسئلتك فقط. اسمح بمشاركة ملخص لياقتك من الإعدادات لإجابات مخصّصة لك."))
                }
                if (messages.isEmpty()) {
                    item {
                        FitCard {
                            Text(tr("Ask me anything about your training, nutrition or progress.", "اسألني أي شيء عن تمرينك أو تغذيتك أو تقدّمك."), style = MaterialTheme.typography.titleSmall)
                            Text(tr("I explain the reasoning behind every number I give you.", "أشرح لك السبب وراء كل رقم أعطيك إياه."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                OutlinedButton(onClick = { programRequest = tr("Create a new 12-week muscle-building program for my schedule.", "أنشئ لي برنامج بناء عضلات جديد لمدة 12 أسبوعًا يناسب جدولي.") }) { Text(tr("Build a program", "ابنِ برنامجًا")) }
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { m -> Bubble(m) }
                if (sending) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp); Text(tr("  Thinking…", "  يفكّر…"), color = Fit.colors.muted) } }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SUGGESTIONS) { s -> AssistChip(onClick = { vm.send(s) }, label = { Text(s) }, enabled = !sending) }
                item { AssistChip(onClick = { programRequest = tr("Create a new 12-week muscle-building program for my schedule.", "أنشئ لي برنامج بناء عضلات جديد لمدة 12 أسبوعًا يناسب جدولي.") }, label = { Text(tr("New 12-week program", "برنامج جديد 12 أسبوعًا")) }) }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it.take(2000) }, placeholder = { Text(tr("Ask your coach…", "اسأل مدربك…")) }, modifier = Modifier.weight(1f), maxLines = 4)
                IconButton(onClick = { vm.send(input); input = "" }, enabled = input.isNotBlank() && !sending) { Icon(Icons.AutoMirrored.Filled.Send, tr("Send", "إرسال")) }
            }
        }
    }

    if (showHistory) {
        var deleting by remember { mutableStateOf<AiConversationEntity?>(null) }
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text(tr("Conversations", "المحادثات")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (conversations.isEmpty()) Text(tr("No conversations yet.", "لا توجد محادثات بعد."))
                    conversations.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { vm.open(c.id); showHistory = false }, modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(c.title, maxLines = 1)
                                    Text(fmtDay(Instant.ofEpochMilli(c.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                                }
                            }
                            IconButton(onClick = { deleting = c }) { Icon(Icons.Default.Delete, tr("Delete", "حذف")) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text(tr("Close", "إغلاق")) } },
        )
        deleting?.let { c -> ConfirmDialog(tr("Delete conversation?", "حذف المحادثة؟"), tr("\"${c.title}\" will be removed from this phone.", "ستُحذف \"${c.title}\" من هذا الجوال."), tr("Delete", "حذف"), { vm.delete(c.id) }, { deleting = null }, destructive = true) }
    }

    programRequest?.let { initial ->
        var text by remember { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { programRequest = null },
            title = { Text(tr("New program", "برنامج جديد")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it.take(600) }, label = { Text(tr("What do you want?", "ماذا تريد؟")) }, minLines = 3)
                    Text(
                        if (ai) tr("The AI builds it only from exercises in your library. You review it before anything changes.", "يبنيه الذكاء الاصطناعي من تمارين مكتبتك فقط، وتراجعه أنت قبل أي تغيير.") else tr("Without an AI backend you can create the standard Upper/Lower program from your profile.", "بدون خادم ذكاء اصطناعي يمكنك إنشاء برنامج علوي/سفلي قياسي من ملفك الشخصي."),
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                }
            },
            confirmButton = {
                if (ai) TextButton(enabled = !busy && text.isNotBlank(), onClick = { vm.draftProgram(text); programRequest = null }) { Text(tr("Draft with AI", "مسودة بالذكاء الاصطناعي")) }
                else TextButton(onClick = { vm.standardProgram(); programRequest = null }) { Text(tr("Create standard program", "أنشئ البرنامج القياسي")) }
            },
            dismissButton = { TextButton(onClick = { programRequest = null }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }

    draft?.let { d ->
        AlertDialog(
            onDismissRequest = { vm.draft.value = null },
            title = { Text(d.draft.template.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(d.draft.template.description, style = MaterialTheme.typography.bodySmall)
                    Text(tr("Why: ${d.draft.rationale}", "السبب: ${d.draft.rationale}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    d.draft.template.days.forEach { day ->
                        Text("${weekdayName(day.weekday)} · ${day.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        day.slots.forEach { s -> Text(tr("• ${d.names[s.exerciseId] ?: s.exerciseId}: ${s.sets}×${s.repMin}–${s.repMax}, rest ${s.restSeconds}s", "• ${d.names[s.exerciseId] ?: s.exerciseId}: ${s.sets}×${s.repMin}–${s.repMax}، راحة ${s.restSeconds} ث"), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = { Button(onClick = vm::accept) { Text(tr("Use this program", "استخدم هذا البرنامج")) } },
            dismissButton = { TextButton(onClick = { vm.draft.value = null }) { Text(tr("Discard", "تجاهل")) } },
        )
    }
}

@Composable
private fun Bubble(m: AiMessageEntity) {
    val mine = m.source == MessageSource.USER
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 340.dp)
                .clip(RoundedCornerShape(18.dp, 18.dp, if (mine) 4.dp else 18.dp, if (mine) 18.dp else 4.dp))
                .background(if (mine) Fit.colors.accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
        ) {
            when (m.source) {
                MessageSource.OFFLINE -> Pill(tr("Offline coach", "المدرب دون اتصال"), Fit.colors.muted, Modifier.padding(bottom = 4.dp))
                MessageSource.ERROR -> Pill(tr("Error", "خطأ"), Fit.colors.bad, Modifier.padding(bottom = 4.dp))
                else -> {}
            }
            Text(if (mine) AnnotatedString(m.content) else markdownLite(m.content), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Renders the small subset of Markdown the coach uses: **bold**, headings and bullet lists. */
fun markdownLite(src: String): AnnotatedString = buildAnnotatedString {
    src.lines().forEachIndexed { i, raw ->
        if (i > 0) append('\n')
        var line = raw
        val heading = line.startsWith("#")
        if (heading) line = line.trimStart('#').trim()
        if (line.startsWith("- ") || line.startsWith("* ")) line = "• " + line.drop(2)
        val parts = line.split("**")
        parts.forEachIndexed { j, part ->
            if (j % 2 == 1 || heading) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
        }
    }
}
