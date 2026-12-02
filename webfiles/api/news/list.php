<?php
/** GET news/list.php → { success, news: [...] } newest first, max 50 */
require_once __DIR__ . '/../lib/bootstrap.php';
api_start();

$mentor = api_mentor();
$rows = db_all('SELECT id, title, body, image_url, link_url, category, impact, created_at FROM news WHERE mentor_id = ? AND published = 1 ORDER BY id DESC LIMIT 50', [$mentor['id']]);
$news = [];
foreach ($rows as $r) {
    $news[] = [
        'id' => (int) $r['id'],
        'title' => $r['title'],
        'body' => $r['body'],
        'image_url' => upload_url($r['image_url']),
        'link_url' => $r['link_url'] ?: null,
        'category' => $r['category'],
        'impact' => $r['impact'] ?: null,
        'created_at' => $r['created_at'],
    ];
}
ok(['news' => $news]);
