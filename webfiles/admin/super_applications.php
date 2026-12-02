<?php
require_once __DIR__ . '/inc/bootstrap.php';
require_once __DIR__ . '/inc/layout.php';

require_super();
$statuses = ['new', 'contacted', 'approved', 'rejected'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $st = post_str('status', 12);
    if (in_array($st, $statuses, true)) {
        db_exec('UPDATE mentor_applications SET status = ? WHERE id = ?', [$st, post_int('id')]);
        flash('success', 'Application updated.');
    }
    redirect('super_applications.php');
}
[$limit, $offset, $page] = pager(50);
$rows = db_all('SELECT * FROM mentor_applications ORDER BY id DESC LIMIT ' . $limit . ' OFFSET ' . $offset);
admin_header('Mentor applications');
?>
<div class="card">
  <div class="table-wrap"><table>
    <thead><tr><th>When</th><th>Applicant</th><th>Business</th><th>Students</th><th>Message</th><th>Status</th><th></th></tr></thead>
    <tbody>
    <?php foreach ($rows as $r): ?>
      <tr>
        <td class="small nowrap"><?= h($r['created_at']) ?></td>
        <td><?= h($r['name']) ?><div class="small"><a href="mailto:<?= h($r['email']) ?>"><?= h($r['email']) ?></a> <?= h($r['phone']) ?></div></td>
        <td><?= h($r['business_name']) ?></td><td><?= h($r['students']) ?></td><td class="small"><?= nl2br(h($r['message'])) ?></td>
        <td><form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="id" value="<?= (int) $r['id'] ?>">
          <select name="status" onchange="this.form.submit()"><?php foreach ($statuses as $s): ?><option<?= selected($r['status'], $s) ?>><?= $s ?></option><?php endforeach; ?></select></form></td>
        <td><a class="btn btn-sm" href="super_mentors.php?from_application=<?= (int) $r['id'] ?>">Create mentor</a></td>
      </tr>
    <?php endforeach; if (!$rows): ?><tr><td colspan="7" class="muted">No applications yet.</td></tr><?php endif; ?>
    </tbody>
  </table></div>
  <?= pager_links($page, count($rows), $limit) ?>
</div>
<?php
admin_footer();
