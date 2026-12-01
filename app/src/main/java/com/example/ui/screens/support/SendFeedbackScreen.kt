package com.example.ui.screens.support

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.feedback.FeedbackRepository
import com.example.data.feedback.FeedbackSubmission
import com.example.telemetry.DexAnalytics
import com.example.ui.theme.*
import com.example.util.LocaleHelper
import kotlinx.coroutines.launch

private enum class SubmissionStatus {
    IDLE,
    SUBMITTING,
    SUCCESS,
    ERROR
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendFeedbackScreen(
    onBackClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    val feedbackTypes = listOf(
        stringResource(R.string.feedback_type_bug),
        stringResource(R.string.feedback_type_suggestion),
        stringResource(R.string.feedback_type_usability),
        stringResource(R.string.feedback_type_calc_issue),
        stringResource(R.string.feedback_type_other)
    )

    var selectedType by remember { mutableStateOf(feedbackTypes[0]) }
    var message by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var submissionStatus by remember { mutableStateOf(SubmissionStatus.IDLE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        DexAnalytics.logFeedbackPageOpen()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.feedback_header_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("feedback_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppBackground)
            )
        },
        containerColor = AppBackground
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (submissionStatus) {
                SubmissionStatus.SUCCESS -> {
                    FeedbackSuccessView(
                        onDone = onBackClick
                    )
                }
                SubmissionStatus.ERROR -> {
                    FeedbackErrorView(
                        errorMessage = errorMessage ?: stringResource(R.string.feedback_error_subtitle),
                        onRetry = {
                            submissionStatus = SubmissionStatus.IDLE
                        }
                    )
                }
                SubmissionStatus.IDLE, SubmissionStatus.SUBMITTING -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Subtitle & intro card
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.feedback_header_subtitle),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            Text(
                                text = stringResource(R.string.feedback_intro),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextSecondary,
                                    lineHeight = 20.sp
                                )
                            )
                        }

                        // Category Selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.feedback_type_label),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            )

                            OptInFeedbackTypeChips(
                                types = feedbackTypes,
                                selectedType = selectedType,
                                onSelectType = { selectedType = it }
                            )
                        }

                        // Feedback Message Field
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.feedback_message_label),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            )

                            OutlinedTextField(
                                value = message,
                                onValueChange = { message = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.feedback_message_placeholder),
                                        color = TextMuted
                                    )
                                },
                                minLines = 5,
                                maxLines = 10,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("feedback_message_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = CardSurface,
                                    unfocusedContainerColor = CardSurface,
                                    focusedBorderColor = PrimaryAccent,
                                    unfocusedBorderColor = BorderColor,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    cursorColor = PrimaryAccent
                                ),
                                enabled = submissionStatus != SubmissionStatus.SUBMITTING
                            )
                        }

                        // Email Field (Optional)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.feedback_email_label),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            )

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.feedback_email_placeholder),
                                        color = TextMuted
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("feedback_email_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = CardSurface,
                                    unfocusedContainerColor = CardSurface,
                                    focusedBorderColor = PrimaryAccent,
                                    unfocusedBorderColor = BorderColor,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    cursorColor = PrimaryAccent
                                ),
                                enabled = submissionStatus != SubmissionStatus.SUBMITTING
                            )

                            Text(
                                text = stringResource(R.string.feedback_email_supporting),
                                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Submit Button
                        Button(
                            onClick = {
                                if (message.trim().isNotBlank()) {
                                    submissionStatus = SubmissionStatus.SUBMITTING
                                    errorMessage = null
                                    scope.launch {
                                        val submission = FeedbackSubmission(
                                            feedbackType = selectedType,
                                            message = message.trim(),
                                            email = email.trim().ifBlank { null }
                                        )
                                        val result = FeedbackRepository.submitFeedback(submission)
                                        result.fold(
                                            onSuccess = {
                                                DexAnalytics.logFeedbackSubmitted(
                                                    feedbackCategory = selectedType,
                                                    appVersion = BuildConfig.VERSION_NAME,
                                                    language = LocaleHelper.getCurrentLanguageTag()
                                                )
                                                submissionStatus = SubmissionStatus.SUCCESS
                                            },
                                            onFailure = { err ->
                                                DexAnalytics.logFeedbackSubmissionFailed(
                                                    feedbackCategory = selectedType,
                                                    errorType = err.message ?: "network_error"
                                                )
                                                errorMessage = err.message
                                                submissionStatus = SubmissionStatus.ERROR
                                            }
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("feedback_submit_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrimaryAccent,
                                disabledContainerColor = PrimaryAccent.copy(alpha = 0.4f)
                            ),
                            enabled = message.trim().isNotBlank() && submissionStatus != SubmissionStatus.SUBMITTING
                        ) {
                            if (submissionStatus == SubmissionStatus.SUBMITTING) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = TextPrimary,
                                        strokeWidth = 2.5.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.feedback_sending),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.feedback_submit_button),
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun OptInFeedbackTypeChips(
    types: List<String>,
    selectedType: String,
    onSelectType: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        types.forEach { type ->
            val isSelected = type == selectedType
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) PrimaryAccent.copy(alpha = 0.2f) else CardSurface)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) PrimaryAccent else BorderColor,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelectType(type) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = PrimaryAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = type,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (isSelected) TextPrimary else TextSecondary,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackSuccessView(
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(SuccessGreen.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = SuccessGreen,
                modifier = Modifier.size(40.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.feedback_success_title),
            style = MaterialTheme.typography.titleLarge.copy(
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.feedback_success_subtitle),
            style = MaterialTheme.typography.bodyMedium.copy(
                color = TextSecondary
            )
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(48.dp)
                .testTag("feedback_done_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryAccent)
        ) {
            Text(
                text = stringResource(R.string.done),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
private fun FeedbackErrorView(
    errorMessage: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(ErrorRed.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = ErrorRed,
                modifier = Modifier.size(40.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.feedback_error_title),
            style = MaterialTheme.typography.titleLarge.copy(
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = TextSecondary
            )
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onRetry,
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(48.dp)
                .testTag("feedback_retry_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryAccent)
        ) {
            Text(
                text = stringResource(R.string.try_again),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}
