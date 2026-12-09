package lifeos.md.tapilot.chat

import lifeos.md.tapilot.theme.TapilotTheme
import lifeos.md.tapilot.theme.tapilotColors
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription


@Composable
fun ChatScreen(controller: ChatController, compact: Boolean = false, voiceConnecting: Boolean = false) {
    val state = controller.state
    val colors = tapilotColors(state.dark, state.paletteId)
    TapilotTheme(state.dark, state.paletteId) {
      CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        var sessions by remember { mutableStateOf(false) }
        val list = rememberLazyListState()
        val busy = state.running || controller.recording || controller.transcribing || controller.picking
        val zh = state.chinese
        fun label(chinese: String, english: String) = if (zh) chinese else english
        val showGuide = state.showFirstTaskGuide && !state.running
        val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
        LaunchedEffect(state.activeConversationId, state.messages.size, state.messages.lastOrNull()?.text, compact, imeBottom, showGuide) {
            if (state.messages.isNotEmpty()) list.animateScrollToItem(state.messages.lastIndex + if (showGuide) 1 else 0)
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
            Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow).then(if (compact) Modifier else Modifier.statusBarsPadding()).height(56.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller.command("settings") }, enabled = !busy) {
                        ChatIcon("settings", colors.onSurfaceVariant, description = label("设置", "Settings"))
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.running) Text(label("正在处理…", "Working…"),
                        color = colors.onSurfaceVariant, fontSize = 12.sp)
                    Box {
                        IconButton(onClick = { sessions = true }, enabled = !busy) {
                            ChatIcon("conversations", colors.onSurfaceVariant, description = label("会话管理", "Manage conversations"))
                        }
                        ConversationDropdown(controller, sessions, onDismiss = { sessions = false })
                    }
                    SpeechPlaybackToggle(controller)

                }
                if (state.needsAccessibility) {
                    TextButton(onClick = { controller.command("accessibility") }, modifier = Modifier.fillMaxWidth()) {
                        Text(label("设备控制未连接 · 前往设置", "Device control is off · Settings"), color = colors.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
                if (!state.configured && state.ready) {
                    TextButton(onClick = { controller.command("settings") }, modifier = Modifier.fillMaxWidth()) {
                        Text(label("配置模型 API，开始对话", "Configure model API to start chatting"))
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().conversationScrollEdges(list, colors.background), state = list,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showGuide) item(key = "first-task-guide") { FirstTaskCard(controller, busy) }
                    if (state.messages.isEmpty()) {
                        item(key = "welcome") {
                            Column(Modifier.fillMaxWidth().then(if (showGuide) Modifier else Modifier.fillParentMaxHeight()).padding(36.dp),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label("有什么需要帮忙？", "How can I help?"), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(10.dp))
                                Text(label("输入任务，或长按输入框说话", "Type a task, or hold the input to speak"),
                                    color = colors.onSurfaceVariant, fontSize = 14.sp)
                            }
                        }
                    } else {
                        items(state.messages, key = { it.id }) { message ->
                            MessageBubble(message, zh, controller, state.running)
                        }
                    }
                }
                state.progress?.let { TaskProgressView(it, controller, zh) }
                state.handoffTaskId?.let { taskId ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(label("等待你处理", "Waiting for you"), fontWeight = FontWeight.Medium)
                        Text(label("按上方说明处理，或在输入框补充信息。继续前会重新检查画面。",
                            "Follow the instructions above, or add details below. The screen will be checked again before continuing."), fontSize = 12.sp)
                        Row {
                            TextButton(onClick = { controller.command("handoffOpenApp") }) { Text(label("返回应用", "Return to app")) }
                            TextButton(onClick = { controller.command("continueTask", id = taskId) }, enabled = !busy) {
                                Text(label("继续任务", "Continue task"))
                            }
                        }
                    }
                }
                if (controller.error.isNotBlank() || controller.playbackError.isNotBlank()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text(controller.error.ifBlank { controller.playbackError }, color = colors.error, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row {
                            if (controller.canRetrySpeech) TextButton(onClick = { controller.retrySpeech() }, enabled = !busy) {
                                Text(label("重试转写", "Retry transcription"))
                            }
                            TextButton(onClick = { controller.dismissError() }) { Text(label("关闭", "Dismiss")) }
                        }
                    }
                }
                if (controller.transcribing || controller.picking || !state.ready) {
                    Text(label(if (controller.picking) "正在读取附件…" else if (controller.transcribing) "正在转写…" else "正在加载…",
                        if (controller.picking) "Reading attachment…" else if (controller.transcribing) "Transcribing…" else "Loading…"),
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = colors.primary, fontSize = 13.sp)
                }
                state.attachment?.let { attachment ->
                    Row(Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AttachmentThumbnail(attachment.preview, Modifier.clickable { controller.command("preview") })
                        Text(attachment.name, Modifier.weight(1f).clickable { controller.command("preview") }.padding(horizontal = 10.dp), fontSize = 13.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { controller.command("removeAttachment") }, enabled = !busy) { Text(label("移除", "Remove")) }
                    }
                }
                if (controller.voiceState.active || voiceConnecting) VoiceConversationPanel(controller, connecting = voiceConnecting) else ChatComposer(controller)
            }
            run {
                RecordingFeedback(controller.willCancel, controller.willSend,
                    if (controller.transcribing) label("正在转文字…", "Transcribing…")
                    else if (controller.willCancel) label("松开取消", "Release to cancel")
                    else if (!controller.willSend) label("松手 填入输入框", "Release to insert text")
                    else label("松开发送", "Release to send"),
                    label("取消", "Cancel"), label("发送", "Send"),
                    controller.audioLevels, controller.recordingSeconds, controller.liveTranscript, controller.transcribing,
                    visible = controller.recording || controller.transcribing,
                    onCancel = controller::cancelRecording,
                    onSend = { controller.moveRecording(RecordingGesture.Send); controller.releaseRecording() })
            }
        }
        state.preview?.let { AttachmentPreview(it, zh) { controller.command("closePreview") } }
        state.confirmation?.let { instruction ->
            var revised by remember(instruction) { mutableStateOf(instruction) }
            AlertDialog(onDismissRequest = { controller.confirm(false, revised) }, title = { Text(label("确认手机操作", "Confirm phone operation")) },
                text = { OutlinedTextField(revised, { revised = it }, maxLines = 6) },
                confirmButton = { TextButton(onClick = { controller.confirm(true, revised) }, enabled = revised.isNotBlank()) { Text(label("执行", "Run")) } },
                dismissButton = { TextButton(onClick = { controller.confirm(false, revised) }) { Text(label("取消", "Cancel")) } })
        }
      }
    }
}

@Composable
internal fun ChatIcon(kind: String, color: Color, modifier: Modifier = Modifier, description: String? = null) {
    Canvas(modifier.size(24.dp).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        val unit = size.width / 24f
        fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, point(x, y), point(x2, y2), 2f * unit, StrokeCap.Round)
        when (kind) {
            "conversations" -> {
                val bubble = Path().apply {
                    moveTo(3 * unit, 3 * unit); lineTo(17 * unit, 3 * unit)
                    lineTo(17 * unit, 13 * unit); lineTo(7 * unit, 13 * unit)
                    lineTo(3 * unit, 17 * unit); close()
                }
                drawPath(bubble, color, style = Stroke(1.8f * unit, join = StrokeJoin.Round))
                line(8f, 17f, 17f, 17f); line(17f, 17f, 21f, 21f)
                line(21f, 21f, 21f, 7f)
            }
            "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            "send" -> { line(12f, 19f, 12f, 5f); line(6f, 11f, 12f, 5f); line(18f, 11f, 12f, 5f) }
            "stop" -> drawRect(color, point(6f, 6f), androidx.compose.ui.geometry.Size(12 * unit, 12 * unit))
            "down" -> { line(7f, 9f, 12f, 14f); line(12f, 14f, 17f, 9f) }
            "waveform" -> {
                line(4f, 10f, 4f, 14f); line(8f, 6f, 8f, 18f); line(12f, 3f, 12f, 21f)
                line(16f, 7f, 16f, 17f); line(20f, 10f, 20f, 14f)
            }
            "mic" -> {
                drawRoundRect(color, point(9f, 3f), androidx.compose.ui.geometry.Size(6 * unit, 12 * unit),
                    androidx.compose.ui.geometry.CornerRadius(3 * unit), style = Stroke(2 * unit))
                val path = Path().apply { moveTo(5 * unit, 11 * unit); cubicTo(5 * unit, 22 * unit, 19 * unit, 22 * unit, 19 * unit, 11 * unit) }
                drawPath(path, color, style = Stroke(2 * unit)); line(12f, 19f, 12f, 22f)
            }
            "settings" -> {
                line(4f, 7f, 7f, 7f); line(13f, 7f, 20f, 7f)
                drawCircle(color, 3 * unit, point(10f, 7f), style = Stroke(2 * unit))
                line(4f, 17f, 11f, 17f); line(17f, 17f, 20f, 17f)
                drawCircle(color, 3 * unit, point(14f, 17f), style = Stroke(2 * unit))
            }
            "keyboard" -> {
                drawRoundRect(color, point(2f, 5f), androidx.compose.ui.geometry.Size(20 * unit, 14 * unit),
                    androidx.compose.ui.geometry.CornerRadius(2 * unit), style = Stroke(2 * unit))
                for (x in listOf(6f, 10f, 14f, 18f)) line(x, 9f, x, 10f)
                line(6f, 15f, 18f, 15f)
            }
        }
    }
}


private fun Modifier.conversationScrollEdges(state: LazyListState, background: Color): Modifier =
    drawWithContent {
        drawContent()
        val fade = minOf(14.dp.toPx(), size.height / 3)
        if (fade <= 0f) return@drawWithContent
        val clear = background.copy(alpha = 0f)
        if (state.canScrollBackward) {
            drawRect(
                brush = Brush.verticalGradient(listOf(background, clear), endY = fade),
                size = Size(size.width, fade),
            )
        }
        if (state.canScrollForward) {
            val start = size.height - fade
            drawRect(
                brush = Brush.verticalGradient(listOf(clear, background), startY = start, endY = size.height),
                topLeft = Offset(0f, start),
                size = Size(size.width, fade),
            )
        }
    }
