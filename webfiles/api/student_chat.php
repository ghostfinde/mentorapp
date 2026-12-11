<?php
require_once __DIR__ . '/lib/bootstrap.php';
require_once __DIR__ . '/lib/student_commerce.php';

api_start();
header('Cache-Control: no-store');
$mentor = api_mentor();
if (!student_commerce_installed()) {
    fail('UNAVAILABLE', 'Mentor chat is not available right now.', 503);
}
$student = commerce_student($mentor);
$mid = (int) $mentor['id'];
$sid = (int) $student['id'];
$action = clean_str(input('action', ''), 20);
if ($action === 'proof_orders') {
    require_method('GET');
    $orders = db_all("SELECT reference, pack_name, status FROM student_scan_orders
        WHERE mentor_id = ? AND student_id = ? AND status IN ('awaiting_proof','review','changes_requested')
        ORDER BY id DESC LIMIT 50", [$mid, $sid]);
    ok(['orders' => $orders]);
}
if ($_SERVER['REQUEST_METHOD'] === 'POST' && $action === 'proof') {
    $reference = clean_str(input('reference', ''), 40);
    $request = commerce_request_id(input('request_id'));
    if ($request === '' || $reference === '') {
        fail('BAD_INPUT', 'Choose a purchase to attach your proof to.');
    }
    if (!scan_order_by_reference($mid, $sid, $reference)) {
        fail('NOT_FOUND', 'Purchase not found.', 404);
    }
    rate_limit_or_fail('scan_proof', ['s' . $sid], 12, 3600, 'Too many uploads. Please try again later.');
    try {
        $proof = mentor_eft_proof($_FILES['proof'] ?? []);
    } catch (DomainException $error) {
        fail('BAD_PROOF', $error->getMessage());
    }
    try {
        if (!scan_order_upload($mid, $sid, $reference, $proof, $request)) {
            fail('ORDER_CLOSED', 'This purchase has already been approved.', 409);
        }
    } catch (DomainException $error) {
        fail('PROOF_NOT_SENT', $error->getMessage(), 409);
    }
} elseif ($_SERVER['REQUEST_METHOD'] === 'POST') {
    $message = clean_str(input('message', ''), 2000);
    $request = commerce_request_id(input('request_id'));
    if ($message === '' || $request === '') {
        fail('BAD_INPUT', 'Enter a message first.');
    }
    rate_limit_or_fail('student_chat', ['s' . $sid], 120, 3600, 'Too many messages. Please wait before sending again.');
    student_chat_send($mid, $sid, 'student', $message, $request);
} else {
    require_method('GET');
}
ok(student_chat_read($mid, $sid, 'student', max(0, input_int('before'))));
