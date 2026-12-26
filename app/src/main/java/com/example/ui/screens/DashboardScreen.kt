package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AttendanceMode
import com.example.data.model.AttendanceRecord
import com.example.data.model.Student
import com.example.data.model.TermConfig
import com.example.ui.components.SandboxBanner
import com.example.ui.components.WeeklyAttendanceBarChart
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.AppUiState
import com.example.util.DateUtils
import java.util.Calendar
import java.util.Locale

private data class AttentionStudentItem(
    val name: String,
    val gender: String,
    val rate: Double
)

private data class DashboardMetrics(
    val amTaken: Boolean,
    val amRecordedCount: Int,
    val amPresentToday: Int,
    val amAbsentToday: Int,
    val pmTaken: Boolean,
    val pmRecordedCount: Int,
    val pmPresentToday: Int,
    val pmAbsentToday: Int,
    val termAverage: Double,
    val sessionsMarked: Int,
    val defaultersCount: Int,
    val perfectCount: Int,
    val morningPresentTotal: Int,
    val morningRate: Double,
    val afternoonPresentTotal: Int,
    val afternoonRate: Double,
    val attentionList: List<AttentionStudentItem>,
    val chartLabels: List<String>,
    val chartRates: List<Float>
)

private fun computeDashboardMetrics(
    students: List<Student>,
    attendance: List<AttendanceRecord>,
    config: TermConfig?
): DashboardMetrics {
    val activeStudents = students.filter { !it.archived }
    val activeIds = activeStudents.map { it.id }.toSet()
    val today = DateUtils.todayIso()

    val amTodayRec = attendance.find { it.key == "${today}_AM" }
    val pmTodayRec = attendance.find { it.key == "${today}_PM" }

    val amTodayFiltered = amTodayRec?.records?.filterKeys { activeIds.contains(it) }.orEmpty()
    val pmTodayFiltered = pmTodayRec?.records?.filterKeys { activeIds.contains(it) }.orEmpty()

    val presentMap = mutableMapOf<Long, Int>()
    val totalMap = mutableMapOf<Long, Int>()
    activeStudents.forEach {
        presentMap[it.id] = 0
        totalMap[it.id] = 0
    }

    var totalPossible = 0
    var totalPresent = 0
    var morningPresent = 0
    var morningTotal = 0
    var afternoonPresent = 0
    var afternoonTotal = 0

    attendance.forEach { rec ->
        val sessionType = rec.session.ifBlank {
            if (rec.key.endsWith("_AM")) "AM" else "PM"
        }
        var sessionPresent = 0
        var sessionTotal = 0
        rec.records.forEach { (sid, status) ->
            if (!activeIds.contains(sid)) return@forEach
            sessionTotal++
            totalMap[sid] = (totalMap[sid] ?: 0) + 1
            totalPossible++
            if (status == "present" || status == "P") {
                sessionPresent++
                presentMap[sid] = (presentMap[sid] ?: 0) + 1
                totalPresent++
            }
        }
        if (sessionType == "AM") {
            morningPresent += sessionPresent
            morningTotal += sessionTotal
        } else {
            afternoonPresent += sessionPresent
            afternoonTotal += sessionTotal
        }
    }

    val attention = mutableListOf<AttentionStudentItem>()
    var defaulters = 0
    var perfect = 0
    activeStudents.forEach { s ->
        val t = totalMap[s.id] ?: 0
        val p = presentMap[s.id] ?: 0
        if (t > 0) {
            val pct = (p * 100.0) / t
            if (pct < 60.0) {
                defaulters++
                attention.add(AttentionStudentItem(s.name, s.gender, pct))
            }
            if (pct == 100.0) perfect++
        }
    }

    val (labels, rates) = computeWeeklyChartSeries(attendance, config, activeIds)

    return DashboardMetrics(
        amTaken = amTodayRec != null,
        amRecordedCount = amTodayRec?.records?.size ?: 0,
        amPresentToday = amTodayFiltered.values.count { it == "present" },
        amAbsentToday = amTodayFiltered.values.count { it == "absent" },
        pmTaken = pmTodayRec != null,
        pmRecordedCount = pmTodayRec?.records?.size ?: 0,
        pmPresentToday = pmTodayFiltered.values.count { it == "present" },
        pmAbsentToday = pmTodayFiltered.values.count { it == "absent" },
        termAverage = if (totalPossible > 0) (totalPresent * 100.0) / totalPossible else 0.0,
        sessionsMarked = attendance.size,
        defaultersCount = defaulters,
        perfectCount = perfect,
        morningPresentTotal = morningPresent,
        morningRate = if (morningTotal > 0) (morningPresent * 100.0) / morningTotal else 0.0,
        afternoonPresentTotal = afternoonPresent,
        afternoonRate = if (afternoonTotal > 0) (afternoonPresent * 100.0) / afternoonTotal else 0.0,
        attentionList = attention.sortedBy { it.rate },
        chartLabels = labels,
        chartRates = rates
    )
}

private fun computeWeeklyChartSeries(
    attendance: List<AttendanceRecord>,
    config: TermConfig?,
    activeIds: Set<Long>
): Pair<List<String>, List<Float>> {
    if (config == null || config.firstMonday.isBlank()) return emptyList<String>() to emptyList()
    val firstCal = DateUtils.parseIso(config.firstMonday) ?: return emptyList<String>() to emptyList()
    val todayCal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diffDays = ((todayCal.timeInMillis - firstCal.timeInMillis) / (1000L * 60 * 60 * 24)).toInt()
    if (diffDays < 0) return emptyList<String>() to emptyList()

    val currentWeek = (diffDays / 7) + 1
    val numWeeks = config.numWeeks.coerceIn(1, 20)
    val maxWeek = minOf(currentWeek, numWeeks)
    val minWeek = maxOf(1, maxWeek - 5)

    val labels = mutableListOf<String>()
    val rates = mutableListOf<Float>()

    for (w in minWeek..maxWeek) {
        val range = DateUtils.getWeekRangeIsos(config.firstMonday, w) ?: continue
        val weekRecs = attendance.filter { it.date >= range.first && it.date <= range.second }
        var present = 0
        var total = 0
        weekRecs.forEach { r ->
            r.records.forEach { (sid, status) ->
                if (activeIds.isNotEmpty() && !activeIds.contains(sid)) return@forEach
                total++
                if (status == "present" || status == "P") present++
            }
        }
        val rate = if (total > 0) ((present * 100f) / total) else 0f
        labels.add("Wk $w")
        rates.add(rate)
    }
    return labels to rates
}

@Composable
fun DashboardScreen(
    uiState: AppUiState,
    onOpenRegisterWithSession: (String) -> Unit,
    onOpenSandboxMenu: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val metrics = remember(uiState.students, uiState.attendance, uiState.termConfig) {
        computeDashboardMetrics(uiState.students, uiState.attendance, uiState.termConfig)
    }
    val todayLabel = remember { DateUtils.formatGlanceDate(DateUtils.todayIso()) }
    val currentHour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val recommendedSession = if (currentHour < 12) "AM" else "PM"
    val currentTaken = if (recommendedSession == "AM") metrics.amTaken else metrics.pmTaken

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (uiState.attendanceMode == AttendanceMode.SANDBOX) {
                item {
                    SandboxBanner(
                        overlaySize = uiState.sandboxOverlaySize,
                        onManageClick = onOpenSandboxMenu
                    )
                }
            }

            item {
                Text(
                    text = "Quick Register",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            item {
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SessionActionCard(
                            title = if (metrics.amTaken) "Morning Register Marked" else "Morning Register Pending",
                            subtitle = if (metrics.amTaken) {
                                "${metrics.amRecordedCount} students recorded."
                            } else {
                                "Take attendance for today's morning session."
                            },
                            buttonLabel = if (metrics.amTaken) "Morning Register Taken" else "Take Morning Register",
                            icon = Icons.Rounded.WbSunny,
                            gradientColors = listOf(Color(0xFF0B63E5), Color(0xFF2B84FF)),
                            onClick = { onOpenRegisterWithSession("AM") },
                            testTag = "morning_register_button",
                            modifier = Modifier.weight(1f)
                        )
                        SessionActionCard(
                            title = if (metrics.pmTaken) "Afternoon Register Marked" else "Afternoon Register Pending",
                            subtitle = if (metrics.pmTaken) {
                                "${metrics.pmRecordedCount} students recorded."
                            } else {
                                "Take attendance for today's afternoon session."
                            },
                            buttonLabel = if (metrics.pmTaken) "Afternoon Register Taken" else "Take Afternoon Register",
                            icon = Icons.Rounded.NightsStay,
                            gradientColors = listOf(Color(0xFF4F46E5), Color(0xFF7C3AED)),
                            onClick = { onOpenRegisterWithSession("PM") },
                            testTag = "afternoon_register_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SessionActionCard(
                            title = if (metrics.amTaken) "Morning Register Marked" else "Morning Register Pending",
                            subtitle = if (metrics.amTaken) {
                                "${metrics.amRecordedCount} students recorded."
                            } else {
                                "Take attendance for today's morning session."
                            },
                            buttonLabel = if (metrics.amTaken) "Morning Register Taken" else "Take Morning Register",
                            icon = Icons.Rounded.WbSunny,
                            gradientColors = listOf(Color(0xFF0B63E5), Color(0xFF2B84FF)),
                            onClick = { onOpenRegisterWithSession("AM") },
                            testTag = "morning_register_button"
                        )
                        SessionActionCard(
                            title = if (metrics.pmTaken) "Afternoon Register Marked" else "Afternoon Register Pending",
                            subtitle = if (metrics.pmTaken) {
                                "${metrics.pmRecordedCount} students recorded."
                            } else {
                                "Take attendance for today's afternoon session."
                            },
                            buttonLabel = if (metrics.pmTaken) "Afternoon Register Taken" else "Take Afternoon Register",
                            icon = Icons.Rounded.NightsStay,
                            gradientColors = listOf(Color(0xFF4F46E5), Color(0xFF7C3AED)),
                            onClick = { onOpenRegisterWithSession("PM") },
                            testTag = "afternoon_register_button"
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Today at a Glance", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = todayLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlanceSessionTile(
                                label = "AM",
                                taken = metrics.amTaken,
                                present = metrics.amPresentToday,
                                absent = metrics.amAbsentToday,
                                modifier = Modifier.weight(1f)
                            )
                            GlanceSessionTile(
                                label = "PM",
                                taken = metrics.pmTaken,
                                present = metrics.pmPresentToday,
                                absent = metrics.pmAbsentToday,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "${uiState.activeStudents.size} active students",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        if (!currentTaken) {
                            Button(
                                onClick = { onOpenRegisterWithSession(recommendedSession) },
                                modifier = Modifier.fillMaxWidth().testTag("glance_open_register_button")
                            ) {
                                Text("Open $recommendedSession Register")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onOpenRegisterWithSession(recommendedSession) },
                                modifier = Modifier.fillMaxWidth().testTag("glance_review_register_button")
                            ) {
                                Text("Review $recommendedSession Register")
                            }
                        }
                    }
                }
            }

            item {
                Text("Term at a Glance", style = MaterialTheme.typography.titleLarge)
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardStatCard(
                            value = String.format(Locale.US, "%.1f%%", metrics.termAverage),
                            label = "Term Average",
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardStatCard(
                            value = metrics.sessionsMarked.toString(),
                            label = "Sessions Marked",
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardStatCard(
                            value = metrics.defaultersCount.toString(),
                            label = "Below 60%",
                            valueColor = semantic.absent,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardStatCard(
                            value = metrics.perfectCount.toString(),
                            label = "100% Attendance",
                            valueColor = semantic.present,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Session Attendance", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = metrics.morningPresentTotal.toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text("Morning Present", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = String.format(Locale.US, "(%.1f%%)", metrics.morningRate),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = metrics.afternoonPresentTotal.toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text("Afternoon Present", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = String.format(Locale.US, "(%.1f%%)", metrics.afternoonRate),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Attendance Trend", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Weekly attendance rate (last 6 weeks)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        WeeklyAttendanceBarChart(
                            labels = metrics.chartLabels,
                            rates = metrics.chartRates
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Needs Attention (<60%)", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        if (metrics.attentionList.isEmpty()) {
                            Text(
                                text = "No students need attention.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            metrics.attentionList.forEachIndexed { idx, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.name} (${DateUtils.genderCode(item.gender)})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.0f%%", item.rate),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = semantic.absent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (idx < metrics.attentionList.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionActionCard(
    title: String,
    subtitle: String,
    buttonLabel: String,
    icon: ImageVector,
    gradientColors: List<Color>,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(gradientColors))
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.9f)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.24f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            ) {
                Text(buttonLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun GlanceSessionTile(
    label: String,
    taken: Boolean,
    present: Int,
    absent: Int,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticColors.current
    Surface(
        color = if (taken) semantic.presentSoft else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (taken) semantic.present else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            if (taken) {
                Text("$present present", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$absent absent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Pending",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DashboardStatCard(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = valueColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
