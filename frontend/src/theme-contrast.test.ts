import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
const css = readFileSync('src/style.css', 'utf8');


function tokens(block: string) {
  return Object.fromEntries([...block.matchAll(/--([\w-]+):\s*(#[\da-fA-F]{6})/g)].map(([, name, value]) => [name, value]));
}

function luminance(hex: string) {
  const channels = hex.slice(1).match(/../g)!.map((channel) => parseInt(channel, 16) / 255);
  const linear = channels.map((channel) => channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4);
  return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2];
}

function contrast(foreground: string, background: string) {
  const values = [luminance(foreground), luminance(background)].sort((a, b) => b - a);
  return (values[0] + 0.05) / (values[1] + 0.05);
}

describe('theme contrast tokens', () => {
  const darkBlock = css.match(/:root\s*\{([^}]+)\}/)![1];
  const lightBlock = css.match(/:root\[data-theme=["']?light["']?\]\s*\{([^}]+)\}/)![1];

  it.each([
    ['dark', tokens(darkBlock)],
    ['light', tokens(lightBlock)],
  ])('%s foregrounds meet WCAG AA against the page background', (_theme, theme) => {
    for (const background of [theme.bg, theme.surface, theme.raised]) {
      expect(contrast(theme.text, background)).toBeGreaterThanOrEqual(4.5);
      expect(contrast(theme.muted, background)).toBeGreaterThanOrEqual(4.5);
    }
    expect(contrast(theme['button-text'], theme.accent)).toBeGreaterThanOrEqual(4.5);
    for (const severity of ['critical', 'high', 'medium', 'low', 'info']) {
      for (const background of [theme.bg, theme.surface, theme.raised]) {
        expect(contrast(theme[severity], background), severity).toBeGreaterThanOrEqual(4.5);
      }
    }
    for (const state of ['success', 'warning', 'danger']) {
      expect(contrast(theme[state], theme.bg), state).toBeGreaterThanOrEqual(4.5);
    }
  });

  it('uses the requested RepoAudit palette and accessible light theme tokens', () => {
    const dark = tokens(darkBlock);
    const light = tokens(lightBlock);
    expect(dark.bg.toLowerCase()).toBe('#0b1120');
    expect(dark.sidebar.toLowerCase()).toBe('#0d1424');
    expect(dark.surface.toLowerCase()).toBe('#141c2e');
    expect(dark.elevated.toLowerCase()).toBe('#192338');
    expect(dark.accent.toLowerCase()).toBe('#635bff');
    expect(dark.success.toLowerCase()).toBe('#18c79c');
    expect(dark.warning.toLowerCase()).toBe('#f5b942');
    expect(dark.critical.toLowerCase()).toBe('#f05252');
    expect(light.bg.toLowerCase()).toBe('#f4f6fa');
    expect(light.surface.toLowerCase()).toBe('#ffffff');
    expect(light.text.toLowerCase()).toBe('#20283a');
    expect(light.muted.toLowerCase()).toBe('#55627a');
    expect(light.accent.toLowerCase()).toBe('#4f46e5');
    expect(light.low.toLowerCase()).toBe('#1d4ed8');
    expect(light.critical.toLowerCase()).toBe('#b42318');
    expect(light.high.toLowerCase()).toBe('#c2410c');
    expect(light.medium.toLowerCase()).toBe('#854d0e');
    expect(light.info.toLowerCase()).toBe('#55627a');
  });
});
