<?php
/** Keep existing bookmarks pointed at the scan purchase page. */
require_once __DIR__ . '/inc/bootstrap.php';

require_mentor();
header('Location: billing.php?buy=scans', true, 303);
exit;
