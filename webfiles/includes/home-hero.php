<section class="home-hero" aria-labelledby="home-title">
  <div class="home-container home-hero-grid">
    <div class="home-intro">
      <p class="home-eyebrow">For mentors who lead a community</p>
      <h1 id="home-title">Give your community an app with <span>your name on it.</span></h1>
      <p class="home-description"><?= e($homeDescription) ?></p>
      <div class="cta home-hero-actions">
        <a class="btn btn-primary" href="#apply">Become a Mentor</a>
        <a class="btn" href="#how"><span class="home-play" aria-hidden="true"></span>See How It Works</a>
      </div>
    </div>

    <div class="home-preview" id="preview" data-home-preview>
      <div class="preview-heading">
        <h2><span class="preview-symbol" aria-hidden="true">▣</span> Interactive preview</h2>
        <div class="preview-tabs" role="tablist" aria-label="Preview type">
          <button type="button" role="tab" id="student-tab" aria-controls="student-panel" aria-selected="true">Member app</button>
          <button type="button" role="tab" id="public-tab" aria-controls="public-panel" aria-selected="false" tabindex="-1">Public page</button>
        </div>
      </div>
      <div class="preview-layout">
        <div class="preview-device">
          <div class="preview-status" aria-hidden="true"><span>9:41</span><span class="preview-camera"></span><span class="preview-battery"></span></div>
          <div class="preview-app" id="student-panel" role="tabpanel" aria-labelledby="student-tab">
            <div class="preview-app-brand">
              <span class="preview-monogram" data-academy-initials aria-hidden="true"><?= e($demoInitials) ?></span>
              <div><strong data-academy-name><?= e($demoBrand) ?></strong><small>Member app</small></div>
            </div>
            <section class="preview-scanner" id="preview-scanner" aria-labelledby="scanner-title">
              <div class="preview-chart" aria-hidden="true"></div>
              <h3 id="scanner-title">AI Scanner</h3>
              <p>Analyse your chart</p>
              <button type="button" data-demo-open="sample-scan">Scan chart</button>
            </section>
            <h3 class="preview-app-label">Your community</h3>
            <div class="preview-app-tools">
              <button class="preview-tool" type="button" data-demo-open="demo-licence">
                <span class="preview-tool-icon" aria-hidden="true"><span class="preview-icon preview-icon-key"></span></span>
                <span><strong>Bot licence key</strong><small id="demo-licence-status" role="status">Enter a key to unlock access</small></span>
                <span class="preview-chevron" aria-hidden="true">›</span>
              </button>
              <button class="preview-tool" type="button" data-demo-open="demo-lessons">
                <span class="preview-tool-icon" aria-hidden="true"><span class="preview-icon preview-icon-book"></span></span>
                <span><strong>Lessons &amp; resources</strong><small>View your programme</small></span>
              </button>
              <button class="preview-tool" type="button" data-demo-open="demo-updates">
                <span class="preview-tool-icon" aria-hidden="true"><span class="preview-icon preview-icon-bell"></span></span>
                <span><strong>Mentor updates</strong><small>Announcements and news</small></span>
              </button>
            </div>
            <div class="preview-app-nav" aria-label="Member app shortcuts">
              <span aria-current="page"><span class="preview-icon preview-icon-home" aria-hidden="true"></span>Home</span>
              <button type="button" data-demo-open="demo-lessons"><span class="preview-icon preview-icon-book" aria-hidden="true"></span>Learn</button>
              <button type="button" data-demo-open="demo-updates"><span class="preview-icon preview-icon-bell" aria-hidden="true"></span>Updates</button>
            </div>
          </div>
          <div class="preview-public" id="public-panel" role="tabpanel" aria-labelledby="public-tab" hidden>
            <div class="preview-app-brand">
              <span class="preview-monogram" data-academy-initials aria-hidden="true"><?= e($demoInitials) ?></span>
              <div><strong data-academy-name><?= e($demoBrand) ?></strong><small>Public page</small></div>
            </div>
            <div class="preview-programme">
              <p>Open to new members</p>
              <h3>Build your skills with guided practice.</h3>
              <span>Hosted by <strong data-academy-name><?= e($demoBrand) ?></strong></span>
            </div>
            <div class="preview-programme-details">
              <h3>What’s included</h3>
              <p>Follow a clear learning plan, practise with guided lessons, and get updates from your mentor.</p>
              <ul>
                <li>Weekly lessons and resources</li>
                <li>Practical exercises</li>
                <li>Your mentor’s branded member app</li>
              </ul>
              <button class="preview-join" type="button" data-demo-open="demo-join">Join community</button>
            </div>
          </div>
        </div>

        <div class="preview-controls">
          <h3><span class="preview-symbol" aria-hidden="true">▣</span> Mentor workspace</h3>
          <label class="preview-name" for="preview-name">Brand name</label>
          <input id="preview-name" type="text" value="<?= e($demoBrand) ?>" maxlength="40" autocomplete="off">
          <fieldset class="preview-colours">
            <legend>Brand colour</legend>
            <label class="preview-swatch" style="--swatch:#5045c4">
              <input type="radio" name="preview-colour" value="#5045c4" aria-label="Purple" checked><span aria-hidden="true"></span>
            </label>
            <label class="preview-swatch" style="--swatch:#235eae">
              <input type="radio" name="preview-colour" value="#235eae" aria-label="Blue"><span aria-hidden="true"></span>
            </label>
            <label class="preview-swatch" style="--swatch:#08766a">
              <input type="radio" name="preview-colour" value="#08766a" aria-label="Teal"><span aria-hidden="true"></span>
            </label>
          </fieldset>
          <label class="preview-toggle">
            AI Scanner
            <input type="checkbox" role="switch" aria-controls="preview-scanner" checked>
          </label>
          <button class="btn preview-share" type="button" data-demo-open="demo-share"><span aria-hidden="true">↥</span> Share app</button>
        </div>
      </div>
      <p class="preview-hint"><span aria-hidden="true">✓</span> Change the name, colour or tools to see what members get.</p>

      <dialog id="sample-scan" class="preview-dialog" aria-labelledby="sample-scan-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close sample scan" autofocus>×</button>
          <h3 id="sample-scan-title">Sample scan</h3>
          <p>This example shows what a member might see after scanning a chart.</p>
          <dl class="preview-scan-results">
            <div><dt>Sample chart</dt><dd>EUR/USD</dd></div>
            <div><dt>Trend</dt><dd>Upward</dd></div>
            <div><dt>Level to watch</dt><dd>1.0850</dd></div>
          </dl>
          <p class="preview-dialog-note">Example data for the demo.</p>
          <?php site_trading_notice(); ?>
        </div>
      </dialog>

      <dialog id="demo-licence" class="preview-dialog" aria-labelledby="demo-licence-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close licence activation">×</button>
          <h3 id="demo-licence-title">Activate a demo bot licence</h3>
          <p>Try the sample key <code>MENTOR-DEMO-26</code>.</p>
          <form id="preview-licence-form" method="dialog">
            <label for="preview-licence-key">Licence key</label>
            <input id="preview-licence-key" type="text" maxlength="40" required autocomplete="off" spellcheck="false" aria-describedby="preview-licence-error" autofocus>
            <p id="preview-licence-error" class="preview-error" role="alert" hidden>Enter the demo key MENTOR-DEMO-26.</p>
            <button class="btn btn-primary" type="submit">Activate demo licence</button>
          </form>
        </div>
      </dialog>

      <dialog id="demo-share" class="preview-dialog" aria-labelledby="demo-share-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close share preview" autofocus>×</button>
          <h3 id="demo-share-title">Share app</h3>
          <p>Preview the invitation a member receives.</p>
          <div id="preview-invitation" class="preview-invitation">
            <span class="preview-monogram" data-academy-initials aria-hidden="true"><?= e($demoInitials) ?></span>
            <div>
              <strong data-academy-name><?= e($demoBrand) ?></strong>
              <p>Open MentorApp and enter the sample mentor code <strong><?= e($demoMentorCode) ?></strong> to see how you would join.</p>
            </div>
          </div>
          <button class="btn btn-primary" type="button" data-demo-copy>Copy sample invite</button>
          <p class="preview-copy-status" role="status"></p>
        </div>
      </dialog>

      <dialog id="demo-join" class="preview-dialog" aria-labelledby="demo-join-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close community preview" autofocus>×</button>
          <h3 id="demo-join-title">Join <span data-academy-name><?= e($demoBrand) ?></span></h3>
          <p>People can discover what you offer, join your community, and receive an invitation to your branded app.</p>
          <button class="btn btn-primary" type="button" data-demo-open="demo-share">Preview member invitation</button>
        </div>
      </dialog>

      <dialog id="demo-lessons" class="preview-dialog" aria-labelledby="demo-lessons-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close lessons preview" autofocus>×</button>
          <h3 id="demo-lessons-title">Lessons &amp; resources</h3>
          <p><strong>Sample lesson</strong> · Set a learning goal, then use the practice worksheet to track your progress this week.</p>
        </div>
      </dialog>

      <dialog id="demo-updates" class="preview-dialog" aria-labelledby="demo-updates-title">
        <div class="preview-dialog-content">
          <button class="preview-close" type="button" data-demo-close aria-label="Close updates preview" autofocus>×</button>
          <h3 id="demo-updates-title">Mentor updates</h3>
          <p><strong>Sample update</strong> · This week’s practice resources are available in your programme.</p>
        </div>
      </dialog>
    </div>
  </div>

  <ul class="home-container home-offer">
    <li><span class="home-offer-icon" aria-hidden="true">▯</span><div><strong>Branded member app</strong><p>Give members a space under your brand.</p></div></li>
    <li><span class="home-offer-icon" aria-hidden="true">▤</span><div><strong>Public page</strong><p>Show what you offer and how to join.</p></div></li>
    <li><span class="home-offer-icon" aria-hidden="true">▣</span><div><strong>Mentor workspace</strong><p>Manage members, content and tools.</p></div></li>
  </ul>
</section>
