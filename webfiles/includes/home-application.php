<?php
$memberRanges = [
    '1-50' => '1–50',
    '51-200' => '51–200',
    '201-1000' => '201–1,000',
    '1000+' => '1,001+',
];
$contactFields = [
    'name' => ['Your name', 'text', 'name', 120, true],
    'email' => ['Email address', 'email', 'email', 190, true],
    'phone' => ['Phone or WhatsApp number', 'tel', 'tel', 30, false],
];
?>
<section id="apply" class="section home-application" tabindex="-1" aria-labelledby="apply-title" data-mentor-application>
  <div class="home-container application-layout">
    <div class="application-intro">
      <h2 id="apply-title">Become a Mentor</h2>
      <p>Tell us about your community and what you’d like to offer. We’ll get in touch about setting up MentorApp for your brand.</p>
    </div>

    <div class="card application-card">
      <div class="application-confirmation" data-application-success tabindex="-1"<?= $applicationSent ? '' : ' hidden' ?>>
        <span class="application-check" aria-hidden="true">✓</span>
        <h3>Application received.</h3>
        <p>We’ll contact you using the details you provided.</p>
      </div>

      <?php if (!$applicationSent): ?>
        <p class="application-announcement" role="status" data-application-announcement></p>
        <form method="post" action="#apply" data-application-form data-start-step="<?= $isApplicationPost ? 3 : 1 ?>">
          <input type="hidden" name="csrf" value="<?= e($_SESSION['pub_csrf']) ?>">
          <input type="hidden" name="application_id" value="<?= e($applicationId) ?>">
          <div class="hp" hidden aria-hidden="true"><label>Website <input type="text" name="website" tabindex="-1" autocomplete="off"></label></div>
          <p class="application-progress" data-application-step-number role="status" hidden>Step 1 of 3</p>

          <p class="application-error application-form-error" role="alert" tabindex="-1" data-application-form-error<?= isset($applicationErrors['form']) ? '' : ' hidden' ?>><?= e($applicationErrors['form'] ?? '') ?></p>

          <div class="application-step" data-application-step>
            <div class="application-step-heading">
              <h3 tabindex="-1">Your community</h3>
            </div>
            <div class="application-field">
              <label for="application-brand">Brand name</label>
              <input id="application-brand" type="text" name="business_name" autocomplete="organization" maxlength="120" value="<?= e($old['business_name']) ?>">
            </div>
            <fieldset class="application-ranges">
              <legend>How many members do you serve?</legend>
              <div class="application-range-options">
                <?php foreach ($memberRanges as $value => $label): ?>
                  <div class="application-range">
                    <input id="application-members-<?= e($value) ?>" type="radio" name="students" value="<?= e($value) ?>"<?= $old['students'] === $value ? ' checked' : '' ?>>
                    <label for="application-members-<?= e($value) ?>"><?= e($label) ?></label>
                  </div>
                <?php endforeach; ?>
              </div>
            </fieldset>
          </div>

          <div class="application-step" data-application-step>
            <div class="application-step-heading">
              <h3 tabindex="-1">What you offer</h3>
            </div>
            <div class="application-field">
              <label for="application-offer">What do you offer?</label>
              <p id="application-offer-help" class="application-help">Tell us about the services, programmes or resources you provide to your community.</p>
              <textarea id="application-offer" name="message" rows="4" maxlength="3000" aria-describedby="application-offer-help"><?= e($old['message']) ?></textarea>
            </div>
          </div>

          <div class="application-step" data-application-step>
            <div class="application-step-heading">
              <h3 tabindex="-1">How we can reach you</h3>
            </div>
            <div class="application-contact-fields">
              <?php foreach ($contactFields as $key => [$label, $type, $autocomplete, $maxLength, $required]): ?>
                <?php $error = $applicationErrors[$key] ?? ''; ?>
                <div class="application-field">
                  <label for="application-<?= e($key) ?>"><?= e($label) ?><?php if (!$required): ?> <span class="application-optional">Optional</span><?php endif; ?></label>
                  <input id="application-<?= e($key) ?>" name="<?= e($key) ?>" type="<?= e($type) ?>" autocomplete="<?= e($autocomplete) ?>"
                         maxlength="<?= $maxLength ?>" value="<?= e($old[$key]) ?>"<?= $required ? ' required' : '' ?>
                         <?php if ($required): ?>aria-describedby="application-<?= e($key) ?>-error"<?= $error !== '' ? ' aria-invalid="true"' : '' ?><?php endif; ?>>
                  <?php if ($required): ?>
                    <p id="application-<?= e($key) ?>-error" class="application-error" data-application-field-error="<?= e($key) ?>"<?= $error === '' ? ' hidden' : '' ?>><?= e($error) ?></p>
                  <?php endif; ?>
                </div>
              <?php endforeach; ?>
            </div>
            <div class="application-consent">
              <label for="application-consent">
                <input id="application-consent" type="checkbox" name="consent" value="1" required aria-describedby="application-consent-error"<?= $applicationConsent ? ' checked' : '' ?><?= isset($applicationErrors['consent']) ? ' aria-invalid="true"' : '' ?>>
                <span>I agree that MentorApp may contact me about this application.</span>
              </label>
              <a href="privacy.php">Privacy Policy</a>
              <p id="application-consent-error" class="application-error" data-application-field-error="consent"<?= isset($applicationErrors['consent']) ? '' : ' hidden' ?>><?= e($applicationErrors['consent'] ?? '') ?></p>
            </div>
          </div>

          <div class="application-actions">
            <button class="btn application-back" type="button" data-application-back hidden>Back</button>
            <button class="btn btn-primary" type="button" data-application-continue hidden>Continue</button>
            <button class="btn btn-primary" type="submit" data-application-submit>Send application</button>
          </div>
        </form>
      <?php endif; ?>
    </div>
  </div>
</section>
