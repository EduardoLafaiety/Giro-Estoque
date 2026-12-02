import { StrictMode, useEffect, useState } from 'react'
import { Activity, Boxes, CircleUserRound, ClipboardList, LayoutDashboard, LogOut, Package, Plus, Truck } from 'lucide-react'
import { createRoot } from 'react-dom/client'
import { ApiError, api, login, message, post, type User } from './api'
import { Movements, Products, Suppliers } from './Catalog'
import { Dashboard } from './Overview'
import { OrderPage, Orders } from './Orders'
import { ActionForm, Feedback } from './ui'
import './styles.css'

const menu = [
  { id: 'visao-geral', title: 'Visão geral', Icon: LayoutDashboard },
  { id: 'produtos', title: 'Produtos', Icon: Boxes },
  { id: 'fornecedores', title: 'Fornecedores', Icon: Truck },
  { id: 'movimentacoes', title: 'Movimentações', Icon: Activity },
  { id: 'pedidos', title: 'Pedidos de compra', Icon: ClipboardList },
]

function Brand() {
  return <div className="brand"><span className="brand-mark"><Package size={23} strokeWidth={2.1} aria-hidden="true" /></span>
    <div><strong>Giro</strong><small>Estoque e compras</small></div></div>
}

function currentRoute() {
  const [, section, value] = window.location.hash.split('/')
  const page = menu.find(item => item.id === section) ?? menu[0]
  return { page: page.id, title: page.title, detail: value ?? '' }
}

function Workspace({ profile, signedOut }: { profile: User; signedOut: () => void }) {
  const [route, setRoute] = useState(currentRoute)
  const [notice, setNotice] = useState('')
  const [logoutError, setLogoutError] = useState('')
  const [leaving, setLeaving] = useState(false)
  useEffect(() => {
    const onChange = () => { setRoute(currentRoute()); window.scrollTo(0, 0) }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  useEffect(() => {
    if (!notice) return
    const timer = window.setTimeout(() => setNotice(''), 4500)
    return () => window.clearTimeout(timer)
  }, [notice])

  const props = { manager: profile.role === 'GERENTE', notify: setNotice }
  async function signOut() {
    setLeaving(true)
    try {
      await post('/logout')
      signedOut()
    } catch (error) {
      setLogoutError(message(error))
      setLeaving(false)
    }
  }

  return <div className="workspace">
    <a className="skip-link" href="#conteudo" onClick={event => { event.preventDefault(); document.getElementById('conteudo')?.focus() }}>Ir para o conteúdo</a>
    <aside className="sidebar">
      <Brand />
      <nav aria-label="Menu principal">
        {menu.map(({ id, title, Icon }) => <a href={'#/' + id} key={id} aria-current={route.page === id ? 'page' : undefined}>
          <Icon size={19} aria-hidden="true" /><span>{title}</span>
        </a>)}
      </nav>
      <div className="sidebar-user">
        <div className="identity"><span className="avatar"><CircleUserRound size={22} /></span>
          <div><strong>{profile.username}</strong><small>{props.manager ? 'Gerente' : 'Operador'}</small></div></div>
        <button className="icon-button" type="button" aria-label="Sair da conta" title="Sair da conta" onClick={signOut} disabled={leaving}><LogOut size={18} /></button>
      </div>
    </aside>
    <div className="workspace-main">
      <header className="topbar"><span>Gestão de estoque</span><span aria-hidden="true">/</span><strong>{route.title}</strong></header>
      <main id="conteudo" className="content" tabIndex={-1}>
        {logoutError && <Feedback error={logoutError} />}
        {route.page === 'visao-geral' && <>
          <div className="page-heading"><div><h1>Visão geral</h1><p>Acompanhe o estoque e saiba o que precisa comprar.</p></div>
            <a className="button primary" href={props.manager ? '#/pedidos' : '#/movimentacoes'}>
              {props.manager ? <ClipboardList size={19} /> : <Plus size={19} />}
              {props.manager ? 'Ver pedidos' : 'Ver movimentações'}
            </a>
          </div>
          <Dashboard />
        </>}
        {route.page === 'produtos' && <Products key={route.detail} {...props} initialLow={route.detail === 'baixo'} />}
        {route.page === 'fornecedores' && <Suppliers {...props} />}
        {route.page === 'movimentacoes' && <Movements key={route.detail} {...props} productId={/^\d+$/.test(route.detail) ? route.detail : ''} />}
        {route.page === 'pedidos' && ( /^\d+$/.test(route.detail)
          ? <OrderPage key={route.detail} {...props} id={route.detail} /> : <Orders {...props} />)}
      </main>
      <div className="toast-region" role="status" aria-live="polite">{notice && <span className="toast">{notice}</span>}</div>
    </div>
  </div>
}

function App() {
  const [user, setUser] = useState<User | null | undefined>(undefined)
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    api<User>('/me', { signal: controller.signal }).then(setUser).catch(failure => {
      if (controller.signal.aborted) return
      if (!(failure instanceof ApiError) || failure.status !== 401) setError(message(failure))
      setUser(null)
    })
    return () => controller.abort()
  }, [])
  if (user) return <Workspace profile={user} signedOut={() => { setUser(null); setError('') }} />
  if (user === undefined) return <main className="login-layout"><Feedback loading /></main>
  return <main className="login-layout"><section className="login-card">
    <Brand />
    <h1>Entrar no Giro</h1>
    <p>Acesse o estoque e os pedidos da sua loja.</p>
    <Feedback error={error} />
    <ActionForm action="Entrar" submit={async form => {
      const profile = await login(String(form.get('username')), String(form.get('password')))
      setError('')
      setUser(profile)
    }} done={() => {}}>
      <label><span>Usuário</span><input name="username" autoComplete="username" required /></label>
      <label><span>Senha</span><input name="password" type="password" autoComplete="current-password" required /></label>
    </ActionForm>
  </section></main>
}

createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>)
