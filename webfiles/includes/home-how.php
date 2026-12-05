<?php
$howSteps = [
    ['apply', 'Apply', 'Apply to become a mentor', 'Tell us about your community. Once approved, you’ll receive your mentor dashboard and a unique code.'],
    ['brand', 'Brand', 'Make the app yours', 'Add your logo and colours, choose what members can access, and enable tools that fit your community.'],
    ['invite', 'Invite', 'Invite your community', 'Publish a page for what you offer and share your mentor code or QR code. Members use it to open your branded app.'],
    ['manage', 'Manage', 'Manage and grow', 'Share content and updates, manage member access, and track AI scans and sales from your dashboard.'],
];
// This example QR encodes the demo mentor code, not a live invitation.
$howQr = 'iVBORw0KGgoAAAANSUhEUgAAAFwAAABcCAYAAADj79JYAAAAAXNSR0IArs4c6QAAAERlWElmTU0AKgAAAAgAAYdpAAQAAAABAAAAGgAAAAAAA6ABAAMAAAABAAEAAKACAAQAAAABAAAAXKADAAQAAAABAAAAXAAAAABhCMkfAAADPElEQVR4Ae2bQU4DUQxDO4j7XxkQy5eFZf34UyGzyyRx0tfIVBU8Xz8/r/5cI/BxbVIH/RIo8MuHUOCXgX9y3vM8fBSN+SuE81VeLXfar/RVnvN74YrYcr7Al4EquQJXhJbzw8OpTw9i3o3p0W4/99nWc/dhvdqnF05i4bjAw4ApX+AkEo6lh3O+8ijW03OZV/F/m9cLV+/4cr7Al4EquQJXhJbztocvzx9yyvOVpzOv9MYC4Qe98DBgyhc4iYTjAg8DpvzbeTg9mAvTk1U9+/867oVffgcKvMAvE7g8zvZweuj2vq6+W6/23dbjvFoKiYTjAg8DpnyBk0g4lh5++3Mu59FTT/PkST3mt+Ne+DZRoVfgAtB2usC3iQq958cj3/rvw5XHvvn6A38vfCDJPijwLN+hXuADSfbB+BxOz1Qeyfrtdd35rOd+zHNfVc88+xlzXi+chMJxgYcBU77ASSQcDw+n59CzmOd+zLv91HNjznP7We/q8fVTrxdOIuG4wMOAKV/gJBKOh4erecrTmKenuXm1j8pzPuvVPqxnzH7mGffCSSQcF3gYMOULnETC8fg+3PUktZ/rodRT/ax396c++5nnPDfuhbvEDusL/BCg217gLrHDevtzOOfR4+iBrFd51qv4VM/tZz1fv9q3F64ILecLfBmokitwRWg5Pzzc9STuo/pVnh5Jfeapxzz7GbOf+e24F75NVOgVuAC0nS7wbaJCb3i464FCX6ZdD2U992VeLcB+Vc+86uc+vXASDMcFHgZM+QInkXA8PJzz6EHMu7HyPOqpenc/V4/1ah7r+Xp64SQSjgs8DJjyBU4i4Vh6OOcrj2K98jzWq9jVc/flfM471euFk3A4LvAwYMoXOImEY9vDw/sMeeWhKj8E8YD9SL+UZ6t+6vXCSSQcF3gYMOULnETC8dt5OD2RHqryihf7Wc95zDNW9ZzXCyfBcFzgYcCUL3ASCce2h9OTwvsNeeWZbHD3deu5j+rvhfMdCscFHgZM+QInkXAsPZweFd5nfHdBT+Q+Kq/q+XpYz/xp3As/JWj2F7gJ7LS8wE8Jmv3j/zTN/pabBHrhJrDT8gI/JWj2F7gJ7LT8G/aP69EnvNrFAAAAAElFTkSuQmCC';
?>
<section id="how" class="section home-how" aria-labelledby="how-title" tabindex="-1" data-how-section>
  <div class="home-container">
    <h2 id="how-title">How MentorApp works</h2>
    <p class="home-how-intro">Put your brand on the app, invite your community, and manage your content and tools from one dashboard.</p>

    <div class="how-layout">
      <aside class="how-preview" aria-labelledby="how-preview-title">
        <div class="how-preview-top">
          <h3 id="how-preview-title">Example preview</h3>
          <p role="status" data-how-preview-status>Step 1 of 4 · Apply</p>
        </div>

        <fieldset class="how-step-picker" aria-label="Choose a step" hidden>
          <?php foreach ($howSteps as $index => [$key, $label, $title]): ?>
            <div class="how-choice">
              <input id="how-choice-<?= e($key) ?>" type="radio" name="how-step" value="<?= $index ?>"
                     aria-labelledby="how-title-<?= e($key) ?>" aria-controls="how-panel-<?= e($key) ?>"<?= $index === 0 ? ' checked' : '' ?>>
              <label for="how-choice-<?= e($key) ?>"><?= e($label) ?></label>
            </div>
          <?php endforeach; ?>
        </fieldset>

        <div class="how-preview-stage">
          <div id="how-panel-apply" class="how-preview-panel" data-how-panel>
            <div class="how-scene">
              <div class="how-mini-dashboard how-dashboard-opening">
                <div class="how-brand-line">
                  <span class="preview-monogram" aria-hidden="true"><?= e($demoInitials) ?></span>
                  <div><strong><?= e($demoBrand) ?></strong><small>Mentor dashboard</small></div>
                </div>
                <div class="how-code-row">
                  <span>Mentor code</span><code class="how-code how-code-appears"><?= e($demoMentorCode) ?></code>
                </div>
              </div>
            </div>
            <p><strong>Dashboard opened.</strong> Your mentor code is ready to share.</p>
          </div>

          <div id="how-panel-brand" class="how-preview-panel" data-how-panel hidden>
            <div class="how-scene">
              <div class="how-mini-phone">
                <div class="how-brand-line">
                  <span class="how-logo-change" aria-hidden="true">
                    <span class="preview-monogram how-logo-before">M</span>
                    <span class="preview-monogram how-logo-after"><?= e($demoInitials) ?></span>
                  </span>
                  <div><strong><?= e($demoBrand) ?></strong><small>Member app</small></div>
                </div>
                <div class="how-scanner-ready"><span>AI Scanner</span><strong>Available</strong></div>
              </div>
            </div>
            <p><strong>Brand applied.</strong> Your logo and colours are live, and AI Scanner is available.</p>
          </div>

          <div id="how-panel-invite" class="how-preview-panel" data-how-panel hidden>
            <div class="how-scene">
              <ol class="how-journey" aria-label="How a member joins">
                <li class="how-journey-page">
                  <strong>Public page</strong><span><?= e($demoBrand) ?></span>
                </li>
                <li class="how-journey-code">
                  <strong>Enter code</strong><code class="how-code how-code-typing"><?= e($demoMentorCode) ?></code>
                  <img src="data:image/png;base64,<?= $howQr ?>" width="32" height="32" alt="Sample QR for <?= e($demoMentorCode) ?>">
                </li>
                <li class="how-journey-app">
                  <strong>App opens</strong><span class="preview-monogram" aria-hidden="true"><?= e($demoInitials) ?></span>
                </li>
              </ol>
            </div>
            <p><strong>Member app opened.</strong> New members use your code or QR to open your branded app.</p>
          </div>

          <div id="how-panel-manage" class="how-preview-panel" data-how-panel hidden>
            <div class="how-scene">
              <div class="how-mini-dashboard">
                <div class="how-brand-line">
                  <span class="preview-monogram" aria-hidden="true"><?= e($demoInitials) ?></span>
                  <div><strong><?= e($demoBrand) ?></strong><small>Mentor dashboard</small></div>
                </div>
                <dl class="how-metrics">
                  <div><dt>Members</dt><dd>48 with access</dd></div>
                  <div><dt>Content</dt><dd>6 updates</dd></div>
                  <div><dt>Activity</dt><dd>128 AI scans</dd><dd>R1 250 in sales</dd></div>
                </dl>
              </div>
            </div>
            <p><strong>Activity at a glance.</strong> Manage member access, content, AI scans and sales.</p>
          </div>
        </div>
      </aside>

      <ol class="how-steps" role="list">
        <?php foreach ($howSteps as $index => [$key, $label, $title, $description]): ?>
          <li class="how-step" data-how-step<?= $index === 0 ? ' data-active' : '' ?>>
            <span class="how-step-number" aria-hidden="true"><?= $index + 1 ?></span>
            <h3 id="how-title-<?= e($key) ?>"><label for="how-choice-<?= e($key) ?>"><?= e($title) ?></label></h3>
            <p><?= e($description) ?></p>
          </li>
        <?php endforeach; ?>
      </ol>
    </div>

    <a class="btn btn-primary how-cta" href="#apply">Become a Mentor</a>
  </div>
</section>
