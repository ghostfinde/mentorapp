<?php
/** Compatibility route for older dashboard bookmarks and open layout forms. */
require_once __DIR__ . '/inc/bootstrap.php';

$mentor = require_mentor();
$mid = (int) $mentor['id'];
$error = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $reset = post_str('action', 10) === 'reset';
    $layout = $reset ? null : layout_normalize($_POST + ['show_greeting' => false]);

    $pdo = db();
    try {
        $pdo->beginTransaction();
        $previous = db_one('SELECT layout_json FROM mentors WHERE id = ? FOR UPDATE', [$mid]);
        $backgroundImage = $previous ? mentor_background_image_path($previous) : null;
        $centreImage = $previous ? mentor_centre_image_path($previous) : null;
        $design = $previous ? mentor_layout($previous)['design'] : null;
        if ($backgroundImage !== null || $centreImage !== null || $design !== null) {
            $layout ??= layout_defaults();
            $layout['design'] = $design;
            if ($backgroundImage !== null) {
                $layout['background_image_path'] = $backgroundImage;
            }
            if ($centreImage !== null) {
                $layout['centre_image_path'] = $centreImage;
            }
        }
        db_exec(
            'UPDATE mentors SET layout_json = ?, updated_at = ? WHERE id = ?',
            [$layout === null ? null : json_encode($layout, JSON_UNESCAPED_UNICODE), now(), $mid]
        );
        $pdo->commit();
    } catch (PDOException $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        error_log('Mentor layout save failed: ' . $e->getCode());
        $error = 'We couldn’t save the layout. Your draft is still here. Please try again.';
        http_response_code(503);
    }

    if (($_SERVER['HTTP_ACCEPT'] ?? '') === 'application/json') {
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode(['saved' => $error === '', 'error' => $error]);
        exit;
    }
    if ($error === '') {
        flash('success', $reset ? 'Layout reset to the defaults.' : 'Layout saved.');
    } else {
        flash('error', $error);
    }
}

redirect('branding.php?tab=layout');
