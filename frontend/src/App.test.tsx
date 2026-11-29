import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, useLocation } from 'react-router-dom';
import App, { allowsMotion, FindingDrawer, findingsCountLabel, initialFilters, scoreVerdict, shortFindingTitle } from './App';
import { filterAndSortFindings } from './utils';

vi.mock('./api', () => ({
  api: { getScan: vi.fn().mockResolvedValue({ scanId: 'scan-123', repositoryUrl: 'https://github.com/acme/widget', status: 'QUEUED' }) },
  ApiError: class ApiError extends Error { status?: number },
}));

function LocationProbe() {
  const location = useLocation();
  return <output data-testid="route">{location.pathname}</output>;
}

describe('recent scan navigation', () => {
  afterEach(() => { cleanup(); vi.unstubAllGlobals(); });
  beforeEach(() => {
    localStorage.setItem('repoaudit.recent', JSON.stringify([{ scanId: 'scan-123', repositoryUrl: 'https://github.com/acme/widget' }]));
  });

  it('clicking a recent scan item changes the route to /scan/:id', async () => {
    render(<MemoryRouter initialEntries={['/']}><App/><LocationProbe/></MemoryRouter>);
    fireEvent.click(await screen.findByRole('link', { name: /acme\/widget/i }));
    await waitFor(() => expect(screen.getByTestId('route')).toHaveTextContent('/scan/scan-123'));
    expect(await screen.findByText('scan-123')).toBeInTheDocument();
  });

  it('uses a concise rule title and defaults severity to all', () => {
    expect(shortFindingTitle({ id: 'x', ruleId: 'python.security.audit.high-risk-shell-use', message: 'Long scanner message' })).toBe('high risk shell use');
    expect(initialFilters.severity).toBe('');
    expect(filterAndSortFindings([{ id: 'finding' }], initialFilters)).toHaveLength(1);
  });

  it('labels scan health using score and worst severity', () => {
    expect(scoreVerdict(90, 'CRITICAL')).toBe('Critical');
    expect(scoreVerdict(88, 'HIGH')).toBe('Needs attention');
    expect(scoreVerdict(49, 'MEDIUM')).toBe('At risk');
    expect(scoreVerdict(80, 'LOW')).toBe('Healthy');
    expect(scoreVerdict(null)).toBe('Not scored');
  });

  it('persists the selected theme', async () => {
    localStorage.setItem('repoaudit.theme', 'dark');
    render(<MemoryRouter initialEntries={['/']}><App/></MemoryRouter>);
    await waitFor(() => expect(document.documentElement.dataset.theme).toBe('dark'));
    fireEvent.click(screen.getByRole('button', { name: 'Switch to light theme' }));
    expect(localStorage.getItem('repoaudit.theme')).toBe('light');
    await waitFor(() => expect(document.documentElement.dataset.theme).toBe('light'));
  });

  it('disables animation when reduced motion is requested', () => {
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({ matches: true }));
    expect(allowsMotion()).toBe(false);
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({ matches: false }));
    expect(allowsMotion()).toBe(true);
  });

  it('reports the filtered finding total and partial scan status', () => {
    expect(findingsCountLabel(205)).toBe('205 shown');
    expect(findingsCountLabel(37, true)).toBe('37 shown · Partial scan');
  });

  it('shows a scanner description and shortened heading in the drawer', () => {
    const message = 'The scanner emitted a long message that should appear only once.';
    render(<MemoryRouter><FindingDrawer finding={{ id: 'detail', ruleId: 'python.security.audit.shell-injection', message, severity: 'HIGH' }} onClose={() => {}}/></MemoryRouter>);
    expect(screen.getByRole('heading', { name: 'shell injection' })).toBeInTheDocument();
    expect(screen.getAllByText(message)).toHaveLength(1);
  });
});
