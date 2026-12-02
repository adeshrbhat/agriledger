import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { Bell, BookOpen, CalendarDays, ChartNoAxesCombined, ClipboardList, Eye, EyeOff, FileDown, LayoutDashboard, LogOut,
  Menu, Moon, Package, Settings, Sprout, Sun, Users, Wallet, X, Wheat } from 'lucide-react'
import { lazy, Suspense, useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { NavLink, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { z } from 'zod'
import { ErrorNotice, Field, Waiting } from '../components/ui'
import { Workspace } from '../contexts/workspace'
import { AttendanceQueueProvider } from '../hooks/attendanceQueue'
import { useFarm } from '../hooks/data'
import { useOnline } from '../hooks/online'
import { api, session, type Login } from '../services/api'
import { dateText } from '../utils/format'

const Dashboard = lazy(() => import('../pages/Dashboard'))
const Employees = lazy(() => import('../pages/Employees'))
const Profile = lazy(() => import('../pages/Profile'))
const Attendance = lazy(() => import('../pages/Attendance'))
const Payments = lazy(() => import('../pages/Payments'))
const Tasks = lazy(() => import('../pages/Tasks'))
const Ledger = lazy(() => import('../pages/Ledger'))
const Reports = lazy(() => import('../pages/Reports'))
const SettingsPage = lazy(() => import('../pages/Settings'))
const Audit = lazy(() => import('../pages/Audit'))
const Finance = lazy(() => import('../pages/Finance'))
const Inventory = lazy(() => import('../pages/Inventory'))
const Plantations = lazy(() => import('../pages/Plantations'))
const Statements = lazy(() => import('../pages/Statements'))
const WorkPlanning = lazy(() => import('../pages/WorkPlanning'))
const Reminders = lazy(() => import('../pages/Reminders'))

const links = [
  { path: '/', title: 'Overview', icon: LayoutDashboard },
  { path: '/reminders', title: 'Notifications', icon: Bell, owner: true, group: 'Overview' },
  { path: '/finance', title: 'Farm finances', icon: Wallet, owner: true, group: 'Finance management' },
  { path: '/employees', title: 'Employees', icon: Users, group: 'Labour management' },
  { path: '/attendance', title: 'Attendance', icon: CalendarDays, group: 'Labour management' },
  { path: '/work-planning', title: 'Work planning', icon: ClipboardList, group: 'Labour management' },
  { path: '/tasks', title: 'Tasks & rates', icon: Wheat, owner: true, group: 'Labour management' },
  { path: '/payments', title: 'Payments', icon: Wallet, owner: true, group: 'Labour management' },
  { path: '/ledger', title: 'Financial ledger', icon: BookOpen, owner: true, group: 'Labour management' },
  { path: '/inventory', title: 'Stock and warehouses', icon: Package, owner: true, group: 'Inventory management' },
  { path: '/plantations', title: 'Plantation operations', icon: Sprout, owner: true, group: 'Plantation management' },
  { path: '/statements', title: 'Statements & Downloads', icon: FileDown, owner: true, group: 'Reports and administration' },
  { path: '/reports', title: 'Reports', icon: ChartNoAxesCombined, group: 'Reports and administration' },
  { path: '/audit', title: 'Audit log', icon: ClipboardList, owner: true, group: 'Reports and administration' },
  { path: '/settings', title: 'Settings', icon: Settings, group: 'Reports and administration' },
]

function Brand() {
  return <div className="brand"><span className="brand-mark"><Sprout size={24} strokeWidth={1.8}/></span><b>AgriLedger</b></div>
}

export function Language() {
  const { t, i18n } = useTranslation()
  return <select aria-label={t('Language')} className="language" value={i18n.language}
    onChange={event => void i18n.changeLanguage(event.target.value)}><option value="en">English</option><option value="kn">ಕನ್ನಡ</option></select>
}

const loginForm = z.object({ username: z.string().trim().min(1, 'Required').max(80), password: z.string().min(1, 'Required').max(72) })
function SignIn({ enter }: { enter: (value: Login) => void }) {
  const { t } = useTranslation()
  const [visible, setVisible] = useState(false)
  const [error, setError] = useState<unknown>()
  const online = useOnline()
  const { register, handleSubmit, formState } = useForm<z.infer<typeof loginForm>>({ resolver: zodResolver(loginForm) })
  const submit = handleSubmit(async value => {
    setError(null)
    try { enter(await api<Login>('/auth/login', 'POST', value)) } catch (failure) { setError(failure) }
  })
  return <main className="login">
    <div className="login-top"><Brand/><Language/></div>
    <div className="login-card">
      <span className="login-icon"><Sprout size={30}/></span>
      <h1>{t('Sign in')}</h1><p>{t('Manage your farm workforce, wages and payments.')}</p>
      <form onSubmit={submit}>
        <Field label="Username"><input autoComplete="username" {...register('username')}/></Field>
        {formState.errors.username && <small role="alert">{t(formState.errors.username.message ?? '')}</small>}
        <Field label="Password"><span className="password"><input type={visible ? 'text' : 'password'}
          autoComplete="current-password" {...register('password')}/><button type="button" className="icon-button"
          aria-label={t(visible ? 'Hide password' : 'Show password')} onClick={() => setVisible(!visible)}>{visible ? <EyeOff size={18}/> : <Eye size={18}/>}</button></span></Field>
        {formState.errors.password && <small role="alert">{t(formState.errors.password.message ?? '')}</small>}
        <ErrorNotice error={error}/>
        {!online && <p role="status">{t('Connect to sign in and open your attendance drafts.')}</p>}
        <button className="button primary" type="submit" disabled={!online || formState.isSubmitting}>{t(formState.isSubmitting ? 'Signing in…' : 'Sign in')}</button>
      </form>
    </div>
  </main>
}

function Shell({ login, leave, notify, toast }: { login: Login; leave: () => Promise<void>; notify: (text: string) => void; toast: string }) {
  const { t } = useTranslation()
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [dark, setDark] = useState(localStorage.getItem('agriledger-theme') === 'dark')
  const online = useOnline()
  const farm = useFarm()
  const location = useLocation()
  const owner = login.role === 'OWNER'
  const active = links.find(link => link.path === '/' ? location.pathname === '/' : location.pathname.startsWith(link.path))
  const groups = [...new Set(links.filter(link => link.group && (owner || !link.owner)).map(link => link.group!))]
  const navigationLink = ({path,title,icon:Icon}:typeof links[number]) => <NavLink key={path} to={path} end={path === '/'}
    title={t(title)} onClick={() => setMobileOpen(false)}><Icon size={19}/><span>{t(title)}</span></NavLink>
  useEffect(() => {
    document.documentElement.dataset.theme = dark ? 'dark' : 'light'
    localStorage.setItem('agriledger-theme', dark ? 'dark' : 'light')
  }, [dark])
  function toggleNavigation() {
    if (matchMedia('(max-width: 760px)').matches) setMobileOpen(!mobileOpen)
    else setCollapsed(!collapsed)
  }
  return <Workspace.Provider value={{ login, notify }}><AttendanceQueueProvider>
    <div className={'shell' + (collapsed ? ' collapsed' : '') + (mobileOpen ? ' mobile-open' : '')}>
      {mobileOpen && <button className="nav-backdrop" aria-label={t('Cancel')} onClick={() => setMobileOpen(false)}/>}
      <aside className="sidebar">
        <div className="sidebar-top"><Brand/><button className="icon-button mobile-close" aria-label={t('Cancel')} onClick={() => setMobileOpen(false)}><X size={20}/></button></div>
        <div className="farm-label"><span className="farm-symbol"><Wheat size={18}/></span><span><strong>{farm.data?.name ?? 'AgriLedger'}</strong><small>{t('Farm workspace')}</small></span></div>
        <nav aria-label={t('Main navigation')}>
          {navigationLink(links[0])}
          {groups.map(group => <details key={group} open>
            <summary>{t(group)}</summary>
            {links.filter(link => link.group===group && (owner || !link.owner)).map(navigationLink)}
          </details>)}
        </nav>
        <div className="sidebar-bottom"><div className="avatar">{login.username[0].toUpperCase()}</div>
          <div className="account"><strong>{login.username}</strong><small>{t(owner ? 'Owner' : 'Supervisor')}</small></div>
          <button type="button" className="icon-button" title={t('Sign out')} aria-label={t('Sign out')} onClick={() => void leave()}><LogOut size={19}/></button>
        </div>
      </aside>
      <div className="workspace">
        <div className="topbar"><div><button type="button" className="icon-button" aria-label={t('Toggle navigation')} onClick={toggleNavigation}><Menu size={20}/></button>
          <span className="breadcrumb">{t(active?.title ?? 'Overview')}</span></div>
          <div>{!online && <span role="status" className="tag">{t('Offline')}</span>}{farm.data?.today && <span className="top-date"><CalendarDays size={16}/>{dateText(farm.data.today)}</span>}
            <Language/><button type="button" className="icon-button" aria-label={t(dark ? 'Light' : 'Dark')} onClick={() => setDark(!dark)}>{dark ? <Sun size={19}/> : <Moon size={19}/>}</button></div>
        </div>
        <main className="content" id="main"><Suspense fallback={<Waiting loading>{null}</Waiting>}>
          <Routes>
            <Route path="/" element={<Dashboard/>}/><Route path="/employees" element={<Employees/>}/>
            <Route path="/employees/:id" element={<Profile/>}/><Route path="/attendance" element={<Attendance/>}/>
            <Route path="/work-planning" element={<WorkPlanning/>}/>
            {owner && <><Route path="/tasks" element={<Tasks/>}/><Route path="/payments" element={<Payments/>}/>
              <Route path="/ledger" element={<Ledger/>}/><Route path="/audit" element={<Audit/>}/>
              <Route path="/finance" element={<Finance/>}/><Route path="/inventory" element={<Inventory/>}/>
              <Route path="/plantations" element={<Plantations/>}/><Route path="/statements" element={<Statements/>}/>
              <Route path="/reminders" element={<Reminders/>}/></>}
            <Route path="/reports" element={<Reports/>}/><Route path="/settings" element={<SettingsPage dark={dark} theme={setDark}/>}/>
            <Route path="*" element={<Navigate to="/" replace/>}/>
          </Routes>
        </Suspense></main>
      </div>
      {toast && <div className="toast" role="status">{t(toast)}</div>}
    </div>
  </AttendanceQueueProvider></Workspace.Provider>
}

export default function App() {
  const [login, setLogin] = useState<Login>()
  const [toast, setToast] = useState('')
  const cache = useQueryClient()
  const navigate = useNavigate()
  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(''), 2800)
    return () => clearTimeout(timer)
  }, [toast])

  const quit = () => {
    session('')
    cache.clear()
    setLogin(undefined)
    setToast('')
    navigate('/', { replace: true })
  }
  const enter = (value: Login) => { session(value.accessToken, quit); setLogin(value) }
  const leave = async () => {
    try { await api('/auth/logout', 'POST'); quit() } catch (error) {
      setToast(error instanceof Error ? error.message : 'Request failed.')
    }
  }
  useEffect(() => {
    if (!login) return
    const timer = setTimeout(quit, Math.max(0, Date.parse(login.expiresAt) - Date.now()))
    return () => clearTimeout(timer)
  }, [login])
  return login ? <Shell login={login} leave={leave} notify={setToast} toast={toast}/> : <SignIn enter={enter}/>
}
