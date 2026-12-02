<?php
/** POST ai/tutor.php { ...identity, question, context } → { success, answer }. No scan charged. */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();
require_method('POST');
@set_time_limit(90);

$mentor = api_mentor();
$student = api_student($mentor);
if ((int) $mentor['ai_tutor_enabled'] !== 1) {
    fail('AI_DISABLED', 'The tutor is switched off for this app.', 403);
}
$question = clean_str(input('question', ''), 500);
$context = clean_str(input('context', ''), 1500);
if ($question === '') {
    fail('BAD_INPUT', 'Ask a question first.', 400);
}
if (!rate_limit_hit('ai_tutor', 's' . $student['id'], (int) AI_TUTOR_DAILY_LIMIT, 86400)) {
    fail('RATE_LIMITED', "You've reached today's tutor limit. Try again tomorrow.", 429);
}

$system = 'You are a patient trading-education tutor inside the "' . $mentor['app_name'] . '" app. '
    . 'Answer the student\'s question about the lesson in plain, friendly English, in at most three short paragraphs. '
    . 'Explain terms simply. This is education only: never give personalised financial advice, never tell the student to buy or sell, '
    . 'and remind them that trading carries risk when relevant. No markdown headings.';
$prompt = ($context !== '' ? "Lesson context:\n" . $context . "\n\n" : '') . "Student question:\n" . $question;

$res = gemini_generate($mentor, [
    'system' => $system,
    'parts' => [['text' => $prompt]],
    'json' => false,
    'max_tokens' => 600,
    'temperature' => 0.5,
]);
if (!$res['ok']) {
    if ($res['code'] === 'AI_TRUNCATED') {
        fail('AI_ERROR', 'The tutor answer was too long. Try a narrower question.', 502);
    }
    fail($res['code'], $res['message'], gemini_error_status($res['code']));
}
ok(['answer' => trim($res['text'])]);
