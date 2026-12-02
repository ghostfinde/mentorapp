<?php
/**
 * The app's home layout ("Mentor OS") that a mentor configures on the dashboard's Layout & style page.
 * Stored as JSON in mentors.layout_json; every field is validated and anything unknown/invalid falls back
 * to the default, so tenant/config.php always returns a complete, valid object.
 */

const LAYOUT_OPTIONS = [
    'home_template' => ['command', 'compact', 'focus'],
    'background' => ['aurora', 'stars', 'gradient', 'solid'],
    'card_style' => ['glass', 'solid', 'outline', 'elevated'],
    'corner' => ['sharp', 'rounded', 'pill'],
    'font' => ['system', 'rounded', 'condensed', 'serif', 'mono'],
    'icon_style' => ['gradient', 'outline', 'solid'],
    'motion' => ['full', 'reduced'],
    'dock' => ['floating', 'classic'],
];

const LAYOUT_TOOLS = ['scanner', 'bot', 'pulse', 'academy'];

/** The app's built-in tool labels (shown when a mentor leaves a label blank). */
const LAYOUT_TOOL_DEFAULTS = [
    'scanner' => ['title' => 'AI Chart Scanner', 'subtitle' => 'Snap any chart. Get entry, stop and target.'],
    'bot' => ['title' => 'AI-Algo Bot', 'subtitle' => 'Scans your market on a schedule and trades for you.'],
    'pulse' => ['title' => 'Market Pulse', 'subtitle' => 'Live structure, levels and setups drawn for you.'],
    'academy' => ['title' => 'Academy', 'subtitle' => 'Interactive lessons, zero to first trade.'],
];

const LAYOUT_HERO_LABEL_MAX = 24;
const LAYOUT_TITLE_MAX = 24;
const LAYOUT_SUBTITLE_MAX = 60;

function layout_defaults(): array
{
    $labels = [];
    foreach (LAYOUT_TOOLS as $t) {
        $labels[$t] = ['title' => '', 'subtitle' => ''];
    }
    return [
        'home_template' => 'command',
        'background' => 'aurora',
        'card_style' => 'glass',
        'corner' => 'rounded',
        'font' => 'system',
        'icon_style' => 'gradient',
        'motion' => 'full',
        'dock' => 'floating',
        'show_greeting' => true,
        'hero_label' => 'SIGNAL CHANNEL',
        'tools_order' => LAYOUT_TOOLS,
        'tool_labels' => $labels,
    ];
}

/** One line of plain text: control characters removed, trimmed, cut to $max characters. */
function layout_text($v, int $max): string
{
    if (!is_string($v)) {
        return '';
    }
    $v = preg_replace('/[\x00-\x1F\x7F]+/u', ' ', $v);
    return clean_str((string) $v, $max);
}

/** Validates any input (array or JSON string) into a complete layout object. */
function layout_normalize($raw): array
{
    if (is_string($raw)) {
        $raw = json_decode($raw, true);
    }
    $in = is_array($raw) ? $raw : [];
    $out = layout_defaults();

    foreach (LAYOUT_OPTIONS as $key => $allowed) {
        if (isset($in[$key]) && is_string($in[$key]) && in_array($in[$key], $allowed, true)) {
            $out[$key] = $in[$key];
        }
    }
    if (array_key_exists('show_greeting', $in)) {
        $g = $in['show_greeting'];
        $out['show_greeting'] = $g === true || $g === 1 || $g === '1' || $g === 'true';
    }
    if (array_key_exists('hero_label', $in) && is_string($in['hero_label'])) {
        $out['hero_label'] = layout_text($in['hero_label'], LAYOUT_HERO_LABEL_MAX); // blank allowed = no label
    }
    if (isset($in['tools_order']) && is_array($in['tools_order'])) {
        $order = array_values(array_filter($in['tools_order'], 'is_string'));
        $sorted = $order;
        sort($sorted);
        $expected = LAYOUT_TOOLS;
        sort($expected);
        if (count($order) === 4 && $sorted === $expected) {
            $out['tools_order'] = $order;
        }
    }
    if (isset($in['tool_labels']) && is_array($in['tool_labels'])) {
        foreach (LAYOUT_TOOLS as $t) {
            $l = $in['tool_labels'][$t] ?? null;
            if (is_array($l)) {
                $out['tool_labels'][$t] = [
                    'title' => layout_text($l['title'] ?? '', LAYOUT_TITLE_MAX),
                    'subtitle' => layout_text($l['subtitle'] ?? '', LAYOUT_SUBTITLE_MAX),
                ];
            }
        }
    }
    return $out;
}

/** The mentor's layout (always complete). */
function mentor_layout(array $mentor): array
{
    return layout_normalize($mentor['layout_json'] ?? null);
}
