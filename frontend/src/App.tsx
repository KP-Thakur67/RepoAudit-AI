import { useCallback, useEffect, useMemo, useState } from 'react';
import type { FormEvent, KeyboardEvent, ReactNode } from 'react';
import { Link, NavLink, Outlet, Route, Routes, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { api, ApiError } from './api';
import { categories, filterAndSortFindings, safeCount, scoreTone, validateRepoUrl } from './utils';
import type { Finding, RemediationResponse, Scan, ScanReport } from './types';

type RecentRecord = { scanId: string; repositoryUrl: string; createdAt?: string };
type RecentScan = { scan: Scan; report?: ScanReport; findings: Finding[] };
type FindingEntry = { scanId: string; repositoryUrl: string; finding: Finding };
type FilterState = { query: string; severity: string; category: string; scanner: string };

export const initialFilters: FilterState = { query: '', severity: '', category: '', scanner: '' };

function readRecent(): RecentRecord[] {
  try {
    const value: unknown = JSON.parse(localStorage.getItem('repoaudit.recent') || '[]');
    if (!Array.isArray(value)) return [];
    return value
      .filter((item): item is RecentRecord => Boolean(item) && typeof item.scanId === 'string' && typeof item.repositoryUrl === 'string')
      .filter((item, index, items) => items.findIndex((candidate) => candidate.scanId === item.scanId) === index)
      .slice(0, 20);
  } catch {
    return [];
  }
}

function saveRecent(record: RecentRecord) {
  const next = [record, ...readRecent().filter((item) => item.scanId !== record.scanId)].slice(0, 20);
  localStorage.setItem('repoaudit.recent', JSON.stringify(next));
  window.dispatchEvent(new Event('repoaudit-recent-change'));
}

function useRecentScans() {
  const [scans, setScans] = useState<RecentScan[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const load = useCallback(async () => {
    const records = readRecent();
    if (!records.length) {
      setScans([]);
      setLoading(false);
      setError('');
      return;
    }
    try {
      const results = await Promise.all(records.map(async (record) => {
        const scan = await api.getScan(record.scanId);
        if (scan.status !== 'COMPLETED') return { scan, findings: [] as Finding[] };
        const [report, findings] = await Promise.all([api.getReport(record.scanId), api.getFindings(record.scanId)]);
        return { scan, report, findings: Array.isArray(findings) ? findings : [] };
      }));
      setScans(results);
      setError('');
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Unable to load recent scans.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let timer: number | undefined;
    const refresh = () => { void load(); };
    refresh();
    window.addEventListener('repoaudit-recent-change', refresh);
    window.addEventListener('storage', refresh);
    return () => {
      if (timer) window.clearTimeout(timer);
      window.removeEventListener('repoaudit-recent-change', refresh);
      window.removeEventListener('storage', refresh);
    };
  }, [load]);

  useEffect(() => {
    if (scans.some(({ scan }) => scan.status === 'QUEUED' || scan.status === 'RUNNING')) {
      const timer = window.setTimeout(() => { void load(); }, 3500);
      return () => window.clearTimeout(timer);
    }
    return undefined;
  }, [scans, load]);

  return { scans, loading, error, refresh: load };
}

function Icon({ name, size = 18 }: { name: string; size?: number }) {
  const shared = { width: size, height: size, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 1.8, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const, 'aria-hidden': true as const };
  const paths: Record<string, ReactNode> = {
    grid: <><rect x="3.5" y="3.5" width="7" height="7" rx="1.2"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.2"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.2"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.2"/></>,
    plus: <><path d="M12 5v14M5 12h14"/></>,
    history: <><path d="M3.5 12a8.5 8.5 0 1 0 2.4-5.9L3.5 8.5"/><path d="M3.5 4.5v4h4M12 7.5V12l3 1.8"/></>,
    shield: <><path d="M12 3 19 6v5.1c0 4.5-2.8 7.8-7 9.9-4.2-2.1-7-5.4-7-9.9V6z"/><path d="m9 12 2 2 4-4"/></>,
    package: <><path d="m12 3 8 4.5v9L12 21l-8-4.5v-9z"/><path d="m4.4 7.7 7.6 4.4 7.6-4.4M12 12.1V21M8 5.3l8 4.5"/></>,
    code: <><path d="m8 8-4 4 4 4M16 8l4 4-4 4M14 5l-4 14"/></>,
    file: <><path d="M7 3.5h7l4 4v13H7z"/><path d="M14 3.5v4h4M10 12h5M10 16h5"/></>,
    chevron: <><path d="m9 18 6-6-6-6"/></>,
    external: <><path d="M14 4h6v6M20 4l-9 9"/><path d="M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6"/></>,
    menu: <><path d="M4 6h16M4 12h16M4 18h16"/></>,
    close: <><path d="m6 6 12 12M18 6 6 18"/></>,
    search: <><circle cx="10.8" cy="10.8" r="6.3"/><path d="m16 16 4.5 4.5"/></>,
    clock: <><circle cx="12" cy="12" r="8.5"/><path d="M12 7v5l3.2 2"/></>,
    copy: <><rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3"/></>,
    sun: <><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4m11.4 11.4 1.4 1.4M2 12h2m16 0h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></>,
    moon: <><path d="M20.5 15.2A8.6 8.6 0 0 1 8.8 3.5 8.7 8.7 0 1 0 20.5 15.2Z"/></>,
    arrow: <><path d="M5 12h14m-6-6 6 6-6 6"/></>,
  };
  return <svg {...shared}>{paths[name] || paths.file}</svg>;
}

function ThemeToggle() {
  const [theme, setTheme] = useState<'dark' | 'light'>(() => {
    const stored = localStorage.getItem('repoaudit.theme');
    return stored === 'light' || stored === 'dark' ? stored : 'dark';
  });
  useEffect(() => { document.documentElement.dataset.theme = theme; }, [theme]);
  function toggle() {
    const next = theme === 'dark' ? 'light' : 'dark';
    localStorage.setItem('repoaudit.theme', next);
    setTheme(next);
  }
  return <button className="icon-button theme-toggle" type="button" onClick={toggle} aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`} title={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`}><Icon name={theme === 'dark' ? 'sun' : 'moon'} /></button>;
}

const navItems = [
  { label: 'Dashboard', to: '/', icon: 'grid', end: true },
  { label: 'New scan', to: '/new-scan', icon: 'plus', end: true },
  { label: 'Scan history', to: '/history', icon: 'history', end: true },
  { label: 'Security findings', to: '/findings/SECURITY', icon: 'shield', end: true },
  { label: 'Dependencies', to: '/findings/DEPENDENCIES', icon: 'package', end: true },
  { label: 'Code quality', to: '/findings/CODE_QUALITY', icon: 'code', end: true },
  { label: 'Documentation', to: '/findings/DOCUMENTATION', icon: 'file', end: true },
];

function AppLayout() {
  const [menuOpen, setMenuOpen] = useState(false);
  const location = useLocation();
  const reportMatch = location.pathname.match(/^\/scan\/([^/]+)/);
  const title = location.pathname === '/' ? 'Dashboard' : location.pathname.startsWith('/new-scan') ? 'New scan' : location.pathname.startsWith('/history') ? 'Scan history' : location.pathname.startsWith('/findings') ? 'Findings' : reportMatch ? 'Scan report' : 'Dashboard';
  useEffect(() => setMenuOpen(false), [location.pathname]);
  return <div className="app-shell">
    <button className={`mobile-scrim ${menuOpen ? 'is-open' : ''}`} aria-label="Close navigation" onClick={() => setMenuOpen(false)} />
    <aside className={`sidebar ${menuOpen ? 'is-open' : ''}`}>
      <Link to="/" className="brand" aria-label="RepoAudit dashboard"><span className="brand-mark"><Icon name="shield" size={20}/></span><span>RepoAudit</span></Link>
      <div className="workspace-label">WORKSPACE</div>
      <nav className="side-nav" aria-label="Main navigation">
        {navItems.map((item) => <NavLink key={item.to} to={item.to} end={item.end} className={({ isActive }) => `nav-item${isActive ? ' active' : ''}`}><Icon name={item.icon}/><span>{item.label}</span>{item.label === 'New scan' && <span className="nav-shortcut">+</span>}</NavLink>)}
      </nav>
      <div className="sidebar-bottom"><div className="local-note"><span className="local-indicator"/><div><strong>Local workspace</strong><small>Scan history is saved here</small></div></div><a className="side-link" href="http://localhost:8081/swagger-ui/index.html" target="_blank" rel="noreferrer"><span>API documentation</span><Icon name="external" size={15}/></a></div>
    </aside>
    <div className="main-column">
      <header className="topbar"><button className="icon-button menu-button" type="button" aria-label="Open navigation" onClick={() => setMenuOpen(true)}><Icon name="menu"/></button><div className="breadcrumb"><span>RepoAudit</span><Icon name="chevron" size={14}/><strong>{title}</strong></div><div className="topbar-actions"><ThemeToggle/></div></header>
      <div className="page-content"><Outlet/></div>
    </div>
  </div>;
}

function PageHeader({ eyebrow, title, description, action }: { eyebrow?: string; title: string; description?: string; action?: ReactNode }) {
  return <div className="page-header"><div>{eyebrow && <p className="eyebrow">{eyebrow}</p>}<h1>{title}</h1>{description && <p className="page-description">{description}</p>}</div>{action && <div className="page-actions">{action}</div>}</div>;
}

function DashboardPage() {
  const { scans, loading, error } = useRecentScans();
  const navigate = useNavigate();
  const completed = scans.find(({ scan, report }) => scan.status === 'COMPLETED' && report);
  const report = completed?.report;
  const recentFindings = completed?.findings || [];
  const severityTotals = severityCounts(report, recentFindings);
  const importantFindings = filterAndSortFindings(recentFindings).slice(0, 5);
  const hasRecords = readRecent().length > 0;
  return <>
    <PageHeader eyebrow="Workspace overview" title="Repository overview" description="A clear view of the latest scans saved in this browser." action={<Link className="button button-primary" to="/new-scan"><Icon name="plus" size={17}/> New scan</Link>} />
    {error && <div className="inline-alert" role="alert">{error}</div>}
    {loading && <DashboardSkeleton/>}
    {!loading && !hasRecords && <EmptyState icon="shield" title="Start with your first repository scan" description="Enter a GitHub repository URL to review security, dependencies, code quality, and documentation." action={<Link className="button button-primary" to="/new-scan">Scan a repository <Icon name="arrow" size={17}/></Link>}/>}
    {!loading && hasRecords && !completed && <section className="panel first-scan-state"><div className="state-icon"><Icon name="clock" size={22}/></div><div><h2>Your scan is in progress</h2><p className="muted">The dashboard will update when a report is ready.</p></div><div className="pending-list">{scans.filter(({ scan }) => scan.status === 'QUEUED' || scan.status === 'RUNNING').slice(0, 3).map(({ scan }) => <Link className="pending-row" key={scan.scanId} to={`/scan/${encodeURIComponent(scan.scanId)}`}><span className={`status-dot ${scan.status.toLowerCase()}`}/><span>{repositoryName(scan.repositoryUrl)}</span><StatusBadge status={scan.status}/></Link>)}</div></section>}
    {!loading && completed && report && <>
      <section className="overview-grid">
        <article className="panel health-panel"><div className="panel-heading"><div><p className="eyebrow">Latest completed scan</p><h2>{repositoryName(completed.scan.repositoryUrl)}</h2></div><Link className="subtle-link" to={`/scan/${encodeURIComponent(completed.scan.scanId)}`}>View report <Icon name="arrow" size={15}/></Link></div><div className="health-content"><HealthRing score={report.overallScore} findings={safeCount(report.totalFindings)}/><div className="health-summary"><div><span className="muted">Health status</span><strong className={`score-status ${scoreTone(report.overallScore).tone}`}>{scoreVerdict(report.overallScore, worstSeverity(recentFindings))}</strong></div><div><span className="muted">Completed</span><strong>{formatDate(completed.scan.completedAt || completed.scan.createdAt)}</strong></div><div><span className="muted">Scan duration</span><strong>{formatDuration(report.scanDurationMs)}</strong></div></div></div><div className="health-footer"><span><span className="status-dot complete"/>Completed</span><span>Scan ID <code>{shortId(completed.scan.scanId)}</code></span></div></article>
        <article className="panel severity-panel"><div className="panel-heading"><div><p className="eyebrow">Latest scan</p><h2>Findings by severity</h2></div><Link className="subtle-link" to="/findings/SECURITY">Explore <Icon name="arrow" size={15}/></Link></div><div className="severity-grid">{(['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'] as const).map((severity) => <Link key={severity} className="severity-stat" to={`/findings?severity=${severity}`}><span className={`severity-dot ${severity.toLowerCase()}`}/><span>{humanize(severity)}</span><strong>{severityTotals[severity]}</strong></Link>)}</div><p className="panel-footnote">Counts reflect the latest completed scan.</p></article>
      </section>
      <section className="section-block"><div className="section-heading"><div><p className="eyebrow">Health breakdown</p><h2>Category scores</h2></div><Link className="subtle-link" to={`/scan/${encodeURIComponent(completed.scan.scanId)}`}>Full report <Icon name="arrow" size={15}/></Link></div><div className="category-grid">{categories.map(([key, label]) => <CategoryCard key={key} categoryKey={key} label={label} value={report.categoryScores?.[key]}/>)}</div></section>
      <section className="dashboard-bottom"><article className="panel recent-panel"><div className="panel-heading"><div><p className="eyebrow">History</p><h2>Recent scans</h2></div><Link className="subtle-link" to="/history">View history <Icon name="arrow" size={15}/></Link></div><ScanTable scans={scans.slice(0, 5)} compact/></article><article className="panel important-panel"><div className="panel-heading"><div><p className="eyebrow">Prioritized</p><h2>Important findings</h2></div><Link className="subtle-link" to={`/scan/${encodeURIComponent(completed.scan.scanId)}`}>All findings <Icon name="arrow" size={15}/></Link></div>{importantFindings.length ? <div className="important-list">{importantFindings.map((finding, index) => <Link className="important-item" key={finding.id || index} to={`/scan/${encodeURIComponent(completed.scan.scanId)}`}><span className={`severity-dot ${(finding.severity || 'INFO').toLowerCase()}`}/><span className="important-copy"><strong>{shortFindingTitle(finding)}</strong><small>{finding.filePath || 'File not provided'}{finding.lineStart != null ? `:${finding.lineStart}` : ''}</small></span><span className="finding-category">{humanCategory(finding.category || '')}</span></Link>)}</div> : <div className="compact-empty">No findings were reported in this scan.</div>}</article></section>
    </>}
    {!loading && hasRecords && <div className="dashboard-refresh"><button className="button button-secondary" type="button" onClick={() => navigate('/history')}>Open scan history</button><span>Showing scans saved in this browser only.</span></div>}
  </>;
}

function DashboardSkeleton() {
  return <div className="skeleton-dashboard" aria-label="Loading dashboard"><div className="skeleton panel"/><div className="skeleton panel"/><div className="skeleton-row">{[0, 1, 2, 3].map((item) => <div className="skeleton panel" key={item}/>)}</div></div>;
}

function EmptyState({ icon, title, description, action }: { icon: string; title: string; description: string; action: ReactNode }) {
  return <section className="empty-state panel"><span className="empty-icon"><Icon name={icon} size={25}/></span><h2>{title}</h2><p>{description}</p>{action}</section>;
}

function NewScanPage() {
  return <>
    <PageHeader eyebrow="New scan" title="Scan a repository" description="Review a GitHub repository with the scanners configured in your workspace."/>
    <ScanForm/>
    <section className="section-block scanner-intro"><div className="section-heading"><div><p className="eyebrow">Included in the scan</p><h2>Repository checks</h2></div></div><div className="scanner-grid">{[
      ['shield', 'Security', 'Detect exposed secrets and risky code patterns.'],
      ['package', 'Dependencies', 'Check package versions for known vulnerabilities.'],
      ['code', 'Code quality', 'Run the configured static analysis tools.'],
      ['file', 'Documentation', 'Review documentation coverage and structure.'],
    ].map(([icon, title, text]) => <article className="scanner-card" key={title}><span><Icon name={icon} size={19}/></span><div><h3>{title}</h3><p>{text}</p></div></article>)}</div></section>
  </>;
}

function ScanForm() {
  const [url, setUrl] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const navigate = useNavigate();
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const value = url.trim();
    if (!validateRepoUrl(value)) {
      setError('Enter a GitHub URL in the format https://github.com/owner/repository.');
      return;
    }
    setError('');
    setBusy(true);
    try {
      const scan = await api.createScan(value);
      if (!scan?.scanId) throw new Error('The API did not return a scan ID.');
      saveRecent({ scanId: scan.scanId, repositoryUrl: scan.repositoryUrl || value, createdAt: scan.createdAt || new Date().toISOString() });
      navigate(`/scan/${encodeURIComponent(scan.scanId)}`);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Unable to start the scan.');
    } finally {
      setBusy(false);
    }
  }
  return <section className="panel scan-form-panel"><div className="form-icon"><Icon name="code" size={21}/></div><div className="form-intro"><h2>Repository URL</h2><p>Paste a public GitHub repository URL to start a scan.</p></div><form onSubmit={submit} noValidate><label htmlFor="repository-url">GitHub repository</label><div className="url-input-wrap"><Icon name="code" size={17}/><input id="repository-url" type="url" autoComplete="url" value={url} onChange={(event) => setUrl(event.target.value)} placeholder="https://github.com/owner/repository" aria-describedby="repo-hint repo-error" aria-invalid={Boolean(error)}/><button className="button button-primary" type="submit" disabled={busy}>{busy ? <><span className="button-spinner"/> Starting scan</> : <>Scan repository <Icon name="arrow" size={16}/></>}</button></div><div className="form-helper"><span id="repo-hint">Example: https://github.com/expressjs/express</span>{error && <span id="repo-error" className="field-error" role="alert">{error}</span>}</div></form><div className="scan-assurance"><span><Icon name="shield" size={15}/> Runs in an isolated sandbox</span><span>Security, dependencies, code quality and documentation</span></div></section>;
}

function ScanHistoryPage() {
  const { scans, loading, error } = useRecentScans();
  return <>
    <PageHeader eyebrow="Workspace" title="Scan history" description="Recent scans saved in this browser. Scan records are retrieved from the RepoAudit API." action={<Link className="button button-primary" to="/new-scan"><Icon name="plus" size={17}/> New scan</Link>}/>
    {error && <div className="inline-alert" role="alert">{error}</div>}
    {loading ? <div className="skeleton history-skeleton"/> : scans.length ? <section className="panel table-panel"><div className="table-summary"><span>{scans.length} {scans.length === 1 ? 'scan' : 'scans'}</span><span>Saved locally in this browser</span></div><ScanTable scans={scans}/></section> : <EmptyState icon="history" title="No scans in this browser yet" description="Start a repository scan and its report will appear here." action={<Link className="button button-primary" to="/new-scan">Start a scan <Icon name="arrow" size={16}/></Link>}/>}
  </>;
}

function ScanTable({ scans, compact = false }: { scans: RecentScan[]; compact?: boolean }) {
  return <div className="table-scroll"><table className="scan-table"><thead><tr><th>Repository</th><th>Status</th><th>Health</th><th>Findings</th><th>Scanned</th><th aria-label="Open report"/></tr></thead><tbody>{scans.map(({ scan, report, findings }) => <tr key={scan.scanId}><td><Link className="repository-cell" to={`/scan/${encodeURIComponent(scan.scanId)}`}><span className="repo-avatar">{repositoryName(scan.repositoryUrl).slice(0, 1).toUpperCase()}</span><span><strong>{repositoryName(scan.repositoryUrl)}</strong><small>{scan.repositoryUrl || 'GitHub repository'}</small></span></Link></td><td><StatusBadge status={scan.status}/></td><td><span className={`table-score ${scoreTone(report?.overallScore).tone}`}>{report?.overallScore ?? '—'}{report?.overallScore != null && <small>/100</small>}</span></td><td>{scan.status === 'COMPLETED' ? safeCount(report?.totalFindings ?? findings.length) : '—'}</td><td>{formatDate(scan.completedAt || scan.createdAt)}</td><td><Link className="row-action" to={`/scan/${encodeURIComponent(scan.scanId)}`} aria-label={`Open report for ${repositoryName(scan.repositoryUrl)}`}><Icon name="chevron" size={17}/></Link></td></tr>)}</tbody></table>{!compact && scans.length === 0 && <div className="compact-empty">No scan records to display.</div>}</div>;
}

function FindingsPage() {
  const { category: routeCategory } = useParams();
  const [searchParams, setSearchParams] = useSearchParams();
  const { scans, loading, error } = useRecentScans();
  const [filters, setFilters] = useState<FilterState>({ ...initialFilters, category: routeCategory || '', severity: searchParams.get('severity') || '' });
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<FindingEntry | null>(null);
  useEffect(() => {
    setFilters((current) => ({ ...current, category: routeCategory || '', severity: searchParams.get('severity') || '' }));
    setPage(0);
  }, [routeCategory, searchParams]);
  useEffect(() => {
    const close = (event: globalThis.KeyboardEvent) => { if (event.key === 'Escape') setSelected(null); };
    window.addEventListener('keydown', close);
    return () => window.removeEventListener('keydown', close);
  }, []);
  const entries = useMemo(() => scans.flatMap(({ scan, findings }) => findings.map((finding) => ({ scanId: scan.scanId, repositoryUrl: scan.repositoryUrl || '', finding }))), [scans]);
  const filtered = useMemo(() => {
    const matching = filterAndSortFindings(entries.map((entry) => entry.finding), filters);
    const ids = new Set(matching);
    return entries.filter((entry) => ids.has(entry.finding));
  }, [entries, filters]);
  const pageSize = 25;
  const pages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const shown = filtered.slice(page * pageSize, (page + 1) * pageSize);
  const categoryTitle = routeCategory ? humanCategory(routeCategory) : 'All findings';
  function updateFilter(key: keyof FilterState, value: string) {
    setFilters((current) => ({ ...current, [key]: value }));
    setPage(0);
    if (key === 'severity') {
      const next = new URLSearchParams(searchParams);
      if (value) next.set('severity', value); else next.delete('severity');
      setSearchParams(next, { replace: true });
    }
  }
  return <>
    <PageHeader eyebrow="Scan results" title={categoryTitle} description="Search, filter, and review findings from completed scans saved in this browser." action={<Link className="button button-secondary" to="/history"><Icon name="history" size={16}/> Scan history</Link>}/>
    {error && <div className="inline-alert" role="alert">{error}</div>}
    {loading ? <div className="skeleton findings-skeleton"/> : scans.length ? <section className="panel findings-panel"><div className="findings-toolbar"><div><strong>{filtered.length}</strong><span>{filtered.length === 1 ? 'finding' : 'findings'}</span><small>across {scans.length} recent scans</small></div><div className="filter-controls"><label className="search-control"><Icon name="search" size={16}/><input aria-label="Search findings" placeholder="Search findings" value={filters.query} onChange={(event) => updateFilter('query', event.target.value)}/></label><select aria-label="Severity" value={filters.severity} onChange={(event) => updateFilter('severity', event.target.value)}><option value="">All severities</option>{['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'].map((severity) => <option key={severity} value={severity}>{humanize(severity)}</option>)}</select><select aria-label="Category" value={filters.category} onChange={(event) => updateFilter('category', event.target.value)}><option value="">All categories</option>{categories.map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select><select aria-label="Scanner" value={filters.scanner} onChange={(event) => updateFilter('scanner', event.target.value)}><option value="">All scanners</option>{[...new Set(entries.map(({ finding }) => finding.scanner).filter((value): value is string => Boolean(value)))].sort().map((scanner) => <option key={scanner} value={scanner}>{scanner}</option>)}</select></div></div><div className="table-scroll findings-table-scroll"><table className="findings-table"><thead><tr><th>Finding</th><th>Severity</th><th>Category</th><th>Location</th><th>Scanner</th><th>Repository</th></tr></thead><tbody>{shown.map((entry, index) => <tr key={entry.finding.id || `${entry.scanId}-${index}`} onClick={() => setSelected(entry)} onKeyDown={(event: KeyboardEvent<HTMLTableRowElement>) => event.key === 'Enter' && setSelected(entry)} tabIndex={0}><td><strong className="finding-title">{shortFindingTitle(entry.finding)}</strong><small className="finding-subtitle">{entry.finding.ruleId || entry.finding.message || 'Finding details'}</small></td><td><SeverityBadge severity={entry.finding.severity}/></td><td>{humanCategory(entry.finding.category || 'Unknown')}</td><td><code className="location-code">{entry.finding.filePath || 'Path unavailable'}{entry.finding.lineStart != null ? `:${entry.finding.lineStart}` : ''}</code></td><td>{entry.finding.scanner || '—'}</td><td>{repositoryName(entry.repositoryUrl)}</td></tr>)}</tbody></table>{!shown.length && <div className="table-empty"><span className="empty-icon"><Icon name="search" size={20}/></span><strong>No findings match these filters</strong><p>Try changing the search or filter values.</p><button className="button button-secondary" onClick={() => { setFilters({ ...initialFilters, category: routeCategory || '' }); setSearchParams({}, { replace: true }); }}>Clear filters</button></div>}</div><div className="pagination"><span>Showing {filtered.length ? page * pageSize + 1 : 0}–{Math.min((page + 1) * pageSize, filtered.length)} of {filtered.length}</span><div><button className="button button-secondary" disabled={page === 0} onClick={() => setPage((current) => Math.max(0, current - 1))}>Previous</button><span>Page {page + 1} of {pages}</span><button className="button button-secondary" disabled={page + 1 >= pages} onClick={() => setPage((current) => Math.min(pages - 1, current + 1))}>Next</button></div></div></section> : <EmptyState icon="shield" title="No scan findings yet" description="Findings appear here after a repository scan completes. Start a scan to see results." action={<Link className="button button-primary" to="/new-scan">Scan a repository <Icon name="arrow" size={16}/></Link>}/>}
    {selected && <FindingDetailDrawer entry={selected} onClose={() => setSelected(null)}/>}
  </>;
}

function ScanReportPage() {
  const { id = '' } = useParams();
  const [scan, setScan] = useState<Scan | null>(null);
  const [report, setReport] = useState<ScanReport | null>(null);
  const [findings, setFindings] = useState<Finding[]>([]);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [elapsed, setElapsed] = useState(0);
  const [filters, setFilters] = useState<FilterState>(initialFilters);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Finding | null>(null);

  useEffect(() => {
    let live = true;
    let timer: number | undefined;
    let failures = 0;
    async function load() {
      try {
        const current = await api.getScan(id);
        if (!live) return;
        setScan(current);
        setError('');
        failures = 0;
        if (current.status === 'COMPLETED') {
          const [nextReport, nextFindings] = await Promise.all([api.getReport(id), api.getFindings(id)]);
          if (live) { setReport(nextReport); setFindings(Array.isArray(nextFindings) ? nextFindings : []); }
        } else if (current.status === 'FAILED') {
          setReport(null);
          setFindings([]);
        }
        if (live && (current.status === 'QUEUED' || current.status === 'RUNNING')) timer = window.setTimeout(load, 3000);
        else if (live) setLoading(false);
      } catch (cause) {
        if (!live) return;
        setError(cause instanceof Error ? cause.message : 'Unable to load this scan.');
        if (cause instanceof ApiError && cause.status === 404) { setLoading(false); return; }
        failures += 1;
        timer = window.setTimeout(load, Math.min(3000 * 2 ** Math.min(failures - 1, 4), 30000));
        setLoading(false);
      }
    }
    void load();
    return () => { live = false; if (timer) window.clearTimeout(timer); };
  }, [id]);

  useEffect(() => {
    if (!scan || (scan.status !== 'QUEUED' && scan.status !== 'RUNNING')) return undefined;
    const started = scan.startedAt || scan.createdAt;
    if (!started) return undefined;
    const update = () => setElapsed(Math.max(0, Date.now() - new Date(started).getTime()));
    update();
    const timer = window.setInterval(update, 1000);
    return () => window.clearInterval(timer);
  }, [scan]);

  useEffect(() => {
    const close = (event: globalThis.KeyboardEvent) => { if (event.key === 'Escape') setSelected(null); };
    window.addEventListener('keydown', close);
    return () => window.removeEventListener('keydown', close);
  }, []);

  const filtered = useMemo(() => filterAndSortFindings(findings, filters), [findings, filters]);
  const pageSize = 20;
  const pages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const shown = filtered.slice(page * pageSize, (page + 1) * pageSize);
  const partial = Boolean(report && Object.values(report.categoryScores || {}).some((value) => value?.status === 'NOT_SCANNED'));
  const repoName = repositoryName(scan?.repositoryUrl);

  function updateFilter(key: keyof FilterState, value: string) {
    setFilters((current) => ({ ...current, [key]: value }));
    setPage(0);
  }

  if (loading && !scan) return <><PageHeader eyebrow="Scan report" title="Loading scan"/><div className="skeleton findings-skeleton"/></>;
  if (!scan) return <><PageHeader eyebrow="Scan report" title="Scan unavailable"/><div className="inline-alert" role="alert">{error || 'This scan could not be found.'} <Link to="/history">Return to scan history</Link></div></>;

  return <>
    <PageHeader eyebrow="Repository report" title={repoName} description={scan.repositoryUrl || 'GitHub repository'} action={<Link className="button button-secondary" to="/history"><Icon name="history" size={16}/> Scan history</Link>}/>
    <div className="report-meta"><StatusBadge status={scan.status}/><span>Scan ID <code>{scan.scanId}</code></span><span>Created {formatDate(scan.createdAt)}</span></div>
    {(scan.status === 'QUEUED' || scan.status === 'RUNNING') && <ScanningPanel scan={scan} elapsed={elapsed}/>}
    {scan.status === 'FAILED' && <div className="inline-alert error-alert" role="alert"><strong>Scan failed</strong><span>{scan.errorMessage || 'The scan could not be completed.'}</span><Link to="/new-scan">Start another scan</Link></div>}
    {error && !loading && <div className="inline-alert" role="alert">{error}<button className="text-link" type="button" onClick={() => window.location.reload()}>Retry</button></div>}
    {scan.status === 'COMPLETED' && report && <>
      <section className="report-summary-grid"><article className="panel report-score-panel"><div className="report-score-copy"><p className="eyebrow">Repository health</p><h2>Overall score</h2><p className="muted">Calculated from completed scan results.</p><strong className={`report-score-value ${scoreTone(report.overallScore).tone}`}>{report.overallScore ?? '—'}<small>{report.overallScore != null ? '/100' : ''}</small></strong><StatusLine status={scoreVerdict(report.overallScore, worstSeverity(findings))}/></div><HealthRing score={report.overallScore} findings={safeCount(report.totalFindings)}/></article><article className="panel report-total-panel"><p className="eyebrow">Scan summary</p><h2>{safeCount(report.totalFindings)} {report.totalFindings === 1 ? 'finding' : 'findings'}</h2><p className="muted">Results from the configured repository scanners.</p><div className="report-quick-stats"><div><span>Critical + high</span><strong>{severityCounts(report, findings).CRITICAL + severityCounts(report, findings).HIGH}</strong></div><div><span>Duration</span><strong>{formatDuration(report.scanDurationMs)}</strong></div><div><span>Scanners</span><strong>{report.scannerCoverage?.length || 0}</strong></div></div></article></section>
      <section className="section-block"><div className="section-heading"><div><p className="eyebrow">Health breakdown</p><h2>Category scores</h2></div></div><div className="category-grid">{categories.map(([key, label]) => <CategoryCard key={key} categoryKey={key} label={label} value={report.categoryScores?.[key]}/>)}</div></section>
      <section className="panel coverage-panel"><div className="panel-heading"><div><p className="eyebrow">Execution details</p><h2>Scanner coverage</h2></div></div>{report.scannerCoverage?.length ? <div className="coverage-grid">{report.scannerCoverage.map((coverage, index) => <article className="coverage-card" key={`${coverage.scanner}-${index}`}><div className="coverage-top"><strong>{coverage.scanner}</strong><StatusBadge status={coverage.status}/></div><div className="coverage-data"><span>{safeCount(coverage.findingCount)} findings</span><span>{formatDuration(coverage.durationMs)}</span></div>{coverage.errorMessage && <p>{coverage.errorMessage}</p>}</article>)}</div> : <div className="compact-empty">Scanner execution details are not available for this report.</div>}</section>
      <section className="panel findings-panel report-findings"><div className="findings-toolbar"><div><p className="eyebrow">Report details</p><h2>Findings <span>{filtered.length}</span></h2>{partial && <small className="partial-note">Some categories were not scanned.</small>}</div><div className="filter-controls"><label className="search-control"><Icon name="search" size={16}/><input aria-label="Search findings" placeholder="Search findings" value={filters.query} onChange={(event) => updateFilter('query', event.target.value)}/></label><select aria-label="Severity" value={filters.severity} onChange={(event) => updateFilter('severity', event.target.value)}><option value="">All severities</option>{['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO'].map((severity) => <option key={severity} value={severity}>{humanize(severity)}</option>)}</select><select aria-label="Category" value={filters.category} onChange={(event) => updateFilter('category', event.target.value)}><option value="">All categories</option>{categories.map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select><select aria-label="Scanner" value={filters.scanner} onChange={(event) => updateFilter('scanner', event.target.value)}><option value="">All scanners</option>{[...new Set(findings.map((finding) => finding.scanner).filter((value): value is string => Boolean(value)))].sort().map((scanner) => <option key={scanner} value={scanner}>{scanner}</option>)}</select></div></div><div className="table-scroll findings-table-scroll"><table className="findings-table"><thead><tr><th>Finding</th><th>Severity</th><th>Category</th><th>Location</th><th>Scanner</th></tr></thead><tbody>{shown.map((finding, index) => <tr key={finding.id || index} onClick={() => setSelected(finding)} onKeyDown={(event: KeyboardEvent<HTMLTableRowElement>) => event.key === 'Enter' && setSelected(finding)} tabIndex={0}><td><strong className="finding-title">{shortFindingTitle(finding)}</strong><small className="finding-subtitle">{finding.ruleId || finding.message || 'Finding details'}</small></td><td><SeverityBadge severity={finding.severity}/></td><td>{humanCategory(finding.category || 'Unknown')}</td><td><code className="location-code">{finding.filePath || 'Path unavailable'}{finding.lineStart != null ? `:${finding.lineStart}` : ''}</code></td><td>{finding.scanner || '—'}</td></tr>)}</tbody></table>{!shown.length && <div className="table-empty"><strong>No findings match these filters</strong><p>Try changing the search or filter values.</p></div>}</div><Pagination page={page} pages={pages} total={filtered.length} pageSize={pageSize} setPage={setPage}/></section>
    </>}
    {scan.status === 'COMPLETED' && !report && <div className="skeleton findings-skeleton" aria-label="Loading scan report"/>}
    {selected && <FindingDetailDrawer entry={{ scanId: scan.scanId, repositoryUrl: scan.repositoryUrl || '', finding: selected }} onClose={() => setSelected(null)}/>}
  </>;
}

function Pagination({ page, pages, total, pageSize, setPage }: { page: number; pages: number; total: number; pageSize: number; setPage: (page: number) => void }) {
  return <div className="pagination"><span>Showing {total ? page * pageSize + 1 : 0}–{Math.min((page + 1) * pageSize, total)} of {total}</span><div><button className="button button-secondary" disabled={page === 0} onClick={() => setPage(Math.max(0, page - 1))}>Previous</button><span>Page {page + 1} of {pages}</span><button className="button button-secondary" disabled={page + 1 >= pages} onClick={() => setPage(Math.min(pages - 1, page + 1))}>Next</button></div></div>;
}

function CategoryCard({ categoryKey, label, value }: { categoryKey: string; label: string; value?: ScanReport['categoryScores'][string] }) {
  const isNotScanned = value?.status === 'NOT_SCANNED';
  const tone = isNotScanned ? 'neutral' : scoreTone(value?.score).tone;
  const score = value?.score;
  return <Link className={`category-card panel ${tone}`} to={`/findings/${categoryKey}`}><div className="category-card-head"><span>{label}</span><Icon name="chevron" size={16}/></div><div className="category-score">{isNotScanned ? 'Not scanned' : score == null ? '—' : <>{score}<small>/100</small></>}</div><div className="category-progress"><span style={{ width: `${isNotScanned || score == null ? 0 : Math.max(0, Math.min(100, score))}%` }}/></div><div className="category-card-foot"><span>{isNotScanned ? 'Not included in this scan' : `${safeCount(value?.findingCount)} findings`}</span><span>{value?.weight == null ? '' : `${value.weight}% weight`}</span></div></Link>;
}

function HealthRing({ score, findings }: { score: number | null; findings: number }) {
  const valid = score != null && Number.isFinite(score);
  const value = valid ? Math.min(100, Math.max(0, score)) : 0;
  const tone = scoreTone(score).tone;
  return <div className={`health-ring ${tone}`} style={{ '--ring-value': `${value * 3.6}deg` } as React.CSSProperties} role="img" aria-label={valid ? `Health score ${value} out of 100` : 'Health score unavailable'}><div><strong>{valid ? value : '—'}</strong>{valid && <small>/100</small>}<span>{findings} {findings === 1 ? 'finding' : 'findings'}</span></div></div>;
}

function ScanningPanel({ scan, elapsed }: { scan: Scan; elapsed: number }) {
  const queued = scan.status === 'QUEUED';
  return <section className="panel scanning-panel"><div className="scanning-icon"><span className="status-dot running"/></div><div className="scanning-copy"><p className="eyebrow">Scan progress</p><h2>{queued ? 'Waiting for a worker' : 'Repository scan in progress'}</h2><p>{queued ? 'Your scan is in the queue and will start when a worker is available.' : 'The configured scanners are reviewing the repository.'}</p><div className="indeterminate-track"><span/></div><span className="muted">Current status: {humanize(scan.status)}</span></div><div className="elapsed"><span>Elapsed</span><strong>{formatDuration(elapsed)}</strong></div></section>;
}

function StatusBadge({ status }: { status?: string | null }) {
  const normalized = (status || 'UNKNOWN').toUpperCase();
  const tone = normalized === 'COMPLETED' || normalized === 'SUCCESS' ? 'success' : normalized === 'RUNNING' ? 'running' : normalized === 'FAILED' || normalized === 'TIMED_OUT' ? 'danger' : normalized === 'QUEUED' ? 'queued' : 'neutral';
  return <span className={`status-badge ${tone}`}><span className="status-dot"/>{humanize(normalized)}</span>;
}

function SeverityBadge({ severity }: { severity?: string | null }) {
  const normalized = (severity || 'INFO').toUpperCase();
  return <span className={`severity-badge ${normalized.toLowerCase()}`}><span className="severity-dot"/>{humanize(normalized)}</span>;
}

export function FindingDrawer({ finding, onClose }: { finding: Finding; onClose: () => void }) {
  return <FindingDetailDrawer entry={{ scanId: '', repositoryUrl: '', finding }} onClose={onClose}/>;
}

function FindingDetailDrawer({ entry, onClose }: { entry: FindingEntry; onClose: () => void }) {
  const { finding } = entry;
  const [tab, setTab] = useState<'overview' | 'remediation' | 'diff'>('overview');
  const [result, setResult] = useState<RemediationResponse | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => { setTab('overview'); setResult(null); setError(''); setBusy(false); }, [finding.id]);

  async function generate(regenerate = false) {
    setBusy(true);
    setError('');
    try {
      setResult(await api.generateRemediation(finding.id, regenerate));
      setTab('remediation');
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Unable to generate a remediation suggestion.');
      setTab('remediation');
    } finally {
      setBusy(false);
    }
  }

  async function copyFix() {
    if (!result || !navigator.clipboard) return;
    try {
      await navigator.clipboard.writeText(result.codeAfter || result.dependencyUpgrade?.change || result.recommendedFix);
      setError('');
    } catch {
      setError('Could not copy the suggestion. Select and copy the text manually.');
    }
  }

  return <div className="drawer-backdrop" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
    <aside className="finding-drawer" role="dialog" aria-modal="true" aria-labelledby="drawer-heading">
      <div className="drawer-top"><span>Finding details</span><button className="icon-button" type="button" aria-label="Close finding details" onClick={onClose}><Icon name="close"/></button></div>
      <div className="drawer-tabs" role="tablist" aria-label="Finding details">
        {[['overview', 'Overview'], ['remediation', 'AI Remediation'], ['diff', 'Code Diff']].map(([key, label]) => <button key={key} className={'drawer-tab' + (tab === key ? ' active' : '')} type="button" role="tab" aria-selected={tab === key} onClick={() => setTab(key as 'overview' | 'remediation' | 'diff')}>{label}</button>)}
      </div>
      <div className="drawer-body">
        {tab === 'overview' && <div role="tabpanel">
          <SeverityBadge severity={finding.severity}/><h2 id="drawer-heading">{shortFindingTitle(finding)}</h2><p className="drawer-summary">{finding.message || finding.title || 'No additional description was provided by the scanner.'}</p>
          <div className="drawer-section"><h3>Location</h3><code>{finding.filePath || 'Path unavailable'}{finding.lineStart != null ? ':' + finding.lineStart : ''}</code></div>
          <div className="drawer-section"><h3>Source</h3><dl><Detail name="Scanner" value={finding.scanner}/><Detail name="Rule ID" value={finding.ruleId}/><Detail name="Category" value={humanCategory(finding.category || '')}/><Detail name="Repository" value={repositoryName(entry.repositoryUrl)}/><Detail name="Scan ID" value={entry.scanId || null}/></dl></div>
          {(finding.dependencyName || finding.fixedVersion || finding.vulnerabilityId) && <div className="drawer-section"><h3>Dependency</h3><dl><Detail name="Package" value={finding.dependencyName}/><Detail name="Current version" value={finding.dependencyVersion}/><Detail name="Fixed version" value={finding.fixedVersion}/><Detail name="Vulnerability" value={finding.vulnerabilityId}/></dl></div>}
          <div className="drawer-section remediation-callout"><h3>Need help fixing this finding?</h3><p>Generate an optional suggestion. No repository files are changed.</p><button className="button button-primary" type="button" onClick={() => generate()} disabled={busy}>{busy ? 'Analyzing finding and generating remediation...' : 'Generate AI Fix'}</button></div>
          {entry.scanId && <Link className="button button-secondary drawer-report-link" to={'/scan/' + encodeURIComponent(entry.scanId)} onClick={onClose}>Open scan report <Icon name="arrow" size={16}/></Link>}
        </div>}
        {tab === 'remediation' && <div role="tabpanel" className="remediation-content">
          <div className="remediation-heading"><div><p className="eyebrow">Optional assistance</p><h2>AI remediation</h2></div>{result && <button className="button button-secondary" type="button" onClick={() => generate(true)} disabled={busy}>Regenerate Suggestion</button>}</div>
          {busy && <div className="remediation-state panel" role="status">Analyzing finding and generating remediation...</div>}
          {error && <div className="inline-alert error-alert" role="alert">{error}<button className="text-link" type="button" onClick={() => generate()}>Try again</button></div>}
          {!result && !busy && !error && <div className="remediation-state panel"><p>Finding metadata is sent to the configured AI service only after you request it. No repository source files are sent.</p><button className="button button-primary" type="button" onClick={() => generate()}>Generate AI Fix</button></div>}
          {result && <div className="remediation-result">
            <div className="remediation-result-head"><p>{result.summary}</p><button className="button button-secondary" type="button" onClick={copyFix}>Copy Fix</button></div>
            {result.cached && <p className="cache-note">Showing a saved suggestion for this finding context.</p>}
            <RemediationSection title="Root cause" text={result.rootCause}/><RemediationSection title="Risk" text={result.riskExplanation}/><RemediationSection title="Recommended fix" text={result.recommendedFix}/>
            {result.dependencyUpgrade && <DependencySuggestion upgrade={result.dependencyUpgrade}/>}
            <StringListSection title="Steps to follow" values={result.stepByStepInstructions}/><StringListSection title="Verification" values={result.verificationSteps}/>
            {result.warnings.length > 0 && <StringListSection title="Warnings" values={result.warnings}/>}
            <p className="confidence-note">Model confidence: {Math.round(result.confidence * 100)}%. Review before applying it.</p>
          </div>}
        </div>}
        {tab === 'diff' && <div role="tabpanel" className="remediation-content"><div className="remediation-heading"><div><p className="eyebrow">Suggested changes</p><h2>Code diff</h2></div></div>
          {!result && <div className="remediation-state panel"><p>Generate a suggestion to see proposed code changes.</p><button className="button button-primary" type="button" onClick={() => generate()} disabled={busy}>Generate AI Fix</button></div>}
          {result?.codeBefore && <div className="code-suggestion"><h3>Finding code</h3><pre><code>{result.codeBefore}</code></pre></div>}
          {result?.codeAfter && <div className="code-suggestion"><h3>Suggested code</h3><pre><code>{result.codeAfter}</code></pre></div>}
          {result?.dependencyUpgrade && <DependencySuggestion upgrade={result.dependencyUpgrade}/>}
          {result && !result.codeBefore && !result.codeAfter && !result.dependencyUpgrade?.change && <div className="remediation-state panel"><p>No verified source snippet was available, so the finding is not displayed as existing code.</p></div>}
          {result && <p className="confidence-note">Suggested changes are not applied or verified automatically.</p>}
        </div>}
      </div>
    </aside>
  </div>;
}

function RemediationSection({ title, text }: { title: string; text: string | null }) {
  if (!text) return null;
  return <section className="remediation-section"><h3>{title}</h3><p>{text}</p></section>;
}

function StringListSection({ title, values }: { title: string; values: string[] }) {
  if (!values.length) return null;
  return <section className="remediation-section"><h3>{title}</h3><ol>{values.map((value, index) => <li key={index}>{value}</li>)}</ol></section>;
}

function DependencySuggestion({ upgrade }: { upgrade: NonNullable<RemediationResponse['dependencyUpgrade']> }) {
  return <section className="remediation-section dependency-suggestion"><h3>Dependency upgrade</h3><dl><Detail name="Package" value={upgrade.packageName}/><Detail name="Current version" value={upgrade.currentVersion}/><Detail name="Scanner fixed version" value={upgrade.fixedVersion}/><Detail name="Manifest" value={upgrade.packageFile}/></dl>{upgrade.change && <pre><code>{upgrade.change}</code></pre>}{upgrade.compatibilityNotes && <p>{upgrade.compatibilityNotes}</p>}</section>;
}
function Detail({ name, value }: { name: string; value?: string | number | null }) {
  return <div><dt>{name}</dt><dd>{value || '—'}</dd></div>;
}

export function allowsMotion() {
  return !(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false);
}

export function scoreVerdict(score: number | null | undefined, worstSeverityValue?: string) {
  if (score == null || !Number.isFinite(score)) return 'Not scored';
  if (worstSeverityValue === 'CRITICAL') return 'Critical';
  if (score < 50) return 'At risk';
  if (worstSeverityValue === 'HIGH' || score < 80) return 'Needs attention';
  return 'Healthy';
}

export function shortFindingTitle(finding: Finding) {
  const parts = finding.ruleId?.split(/[./:\\]/).filter(Boolean);
  const rule = parts?.[parts.length - 1];
  if (rule) return humanize(rule).toLowerCase();
  const title = finding.title?.trim();
  if (title) return humanize(title.length > 90 ? `${title.slice(0, 87)}…` : title).toLowerCase();
  return 'Finding details';
}

export function findingsCountLabel(filteredTotal: number, partial = false) {
  return `${filteredTotal} shown${partial ? ' · Partial scan' : ''}`;
}

function worstSeverity(findings: Finding[]) {
  const rank: Record<string, number> = { CRITICAL: 4, HIGH: 3, MEDIUM: 2, LOW: 1, INFO: 0 };
  return findings.reduce((worst, finding) => (rank[finding.severity || ''] ?? -1) > (rank[worst] ?? -1) ? (finding.severity || '') : worst, '');
}

function severityCounts(report: ScanReport | undefined, findings: Finding[]) {
  const result: Record<'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO', number> = { CRITICAL: 0, HIGH: 0, MEDIUM: 0, LOW: 0, INFO: 0 };
  for (const key of Object.keys(result) as Array<keyof typeof result>) {
    const reported = report?.findingsBySeverity?.[key] ?? (key === 'INFO' ? report?.findingsBySeverity?.INFORMATIONAL : undefined);
    result[key] = reported == null ? findings.filter((finding) => (finding.severity || '').toUpperCase() === key || (key === 'INFO' && (finding.severity || '').toUpperCase() === 'INFORMATIONAL')).length : safeCount(reported);
  }
  return result;
}

function repositoryName(value?: string | null) {
  if (!value) return 'Repository';
  return value.replace(/\.git$/i, '').replace(/\/$/, '').split('/').slice(-2).join('/');
}

function humanize(value: string) {
  return value.replace(/[_-]+/g, ' ').replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/\s+/g, ' ').trim().replace(/\b\w/g, (character) => character.toUpperCase());
}

function humanCategory(value: string) {
  const mapped: Record<string, string> = { SECURITY: 'Security', DEPENDENCIES: 'Dependencies', CODE_QUALITY: 'Code quality', DOCUMENTATION: 'Documentation', STATIC_ANALYSIS: 'Static analysis' };
  return mapped[value] || humanize(value || 'Unknown');
}

function formatDate(value?: string | null) {
  if (!value) return '—';
  const date = new Date(value);
  if (!Number.isFinite(date.getTime())) return '—';
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(date);
}

function formatDuration(value?: number | null) {
  if (value == null || !Number.isFinite(value)) return '—';
  if (value < 1000) return `${Math.max(0, Math.round(value))} ms`;
  const seconds = Math.round(value / 1000);
  return seconds < 60 ? `${seconds}s` : `${Math.floor(seconds / 60)}m ${seconds % 60}s`;
}

function shortId(value: string) {
  return value.length > 12 ? `${value.slice(0, 8)}…${value.slice(-4)}` : value;
}

function StatusLine({ status }: { status: string }) {
  const tone = status === 'Healthy' ? 'success' : status === 'Critical' || status === 'At risk' ? 'danger' : status === 'Not scored' ? 'neutral' : 'warning';
  return <span className={`status-line ${tone}`}><span className="status-dot"/>{status}</span>;
}

export default function App() {
  return <Routes><Route element={<AppLayout/>}><Route index element={<DashboardPage/>}/><Route path="new-scan" element={<NewScanPage/>}/><Route path="history" element={<ScanHistoryPage/>}/><Route path="findings" element={<FindingsPage/>}/><Route path="findings/:category" element={<FindingsPage/>}/><Route path="scan/:id" element={<ScanReportPage/>}/><Route path="*" element={<DashboardPage/>}/></Route></Routes>;
}
