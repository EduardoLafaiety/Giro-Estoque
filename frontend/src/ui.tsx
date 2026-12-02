import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { ChevronLeft, ChevronRight, CircleAlert, LoaderCircle, Search, X } from 'lucide-react'
import { listUrl, message, useResource, type Page } from './api'

export function Panel({ title, subtitle, action, children }: {
  title: string; subtitle?: string; action?: ReactNode; children: ReactNode
}) {
  return <section className="panel">
    <div className="panel-heading"><div><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div>{action}</div>
    {children}
  </section>
}

export function Feedback({ loading, error, empty }: { loading?: boolean; error?: string; empty?: string }) {
  if (loading) return <div className="feedback" role="status"><LoaderCircle className="spin" size={19} /> Carregando…</div>
  if (error) return <div className="feedback error" role="alert"><CircleAlert size={19} /> {error}</div>
  return empty ? <div className="feedback">{empty}</div> : null
}

export function Table({ headers, children }: { headers: string[]; children: ReactNode }) {
  return <div className="table-scroll"><table><thead><tr>
    {headers.map(header => <th key={header} scope="col">{header}</th>)}
  </tr></thead><tbody>{children}</tbody></table></div>
}

export function Primary({ icon, children, onClick }: { icon: ReactNode; children: ReactNode; onClick: () => void }) {
  return <button className="button primary" onClick={onClick}>{icon}{children}</button>
}

export function Pager({ page, hasNext, change }: { page: number; hasNext: boolean; change: (page: number) => void }) {
  return <nav className="pager" aria-label="Paginação">
    <button type="button" className="icon-button" aria-label="Página anterior" disabled={page === 0} onClick={() => change(page - 1)}>
      <ChevronLeft size={18} />
    </button>
    <span>Página {page + 1}</span>
    <button type="button" className="icon-button" aria-label="Próxima página" disabled={!hasNext} onClick={() => change(page + 1)}>
      <ChevronRight size={18} />
    </button>
  </nav>
}

export function Listing<T>({ path, revision, placeholder, filter, filters, headers, empty, render }: {
  path: string; revision: number; placeholder: string; filters?: Record<string, string>; filter?: ReactNode;
  headers: string[]; empty: string; render: (item: T) => ReactNode
}) {
  const [query, setQuery] = useState('')
  const filterKey = JSON.stringify(filters ?? {})
  const [pagination, setPagination] = useState({ filterKey, page: 0 })
  const page = pagination.filterKey === filterKey ? pagination.page : 0
  const setPage = (next: number) => setPagination({ filterKey, page: next })
  useEffect(() => setPagination({ filterKey, page: 0 }), [filterKey])
  const { data, error, loading } = useResource<Page<T>>(listUrl(path, page, query, filters), revision)
  return <div>
    <div className="filters">
      <label className="search"><Search size={18} /><input aria-label={placeholder} placeholder={placeholder} type="search"
        value={query} onChange={event => { setQuery(event.target.value); setPage(0) }} /></label>
      {filter}
    </div>
    <Feedback loading={loading} error={error} empty={data && data.items.length === 0 ? empty : undefined} />
    {data && data.items.length > 0 && <Table headers={headers}>{data.items.map(render)}</Table>}
    {data && (data.hasNext || page > 0) && <Pager page={page} hasNext={data.hasNext} change={setPage} />}
  </div>
}

export function Dialog({ title, close, children }: { title: string; close: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    dialog.current?.showModal()
  }, [])
  return <dialog ref={dialog} aria-labelledby={titleId} onCancel={event => { event.preventDefault(); close() }}>
    <div className="dialog-heading"><h2 id={titleId}>{title}</h2>
      <button type="button" className="icon-button" onClick={close} aria-label="Fechar"><X size={20} /></button>
    </div>
    {children}
  </dialog>
}

export function ActionForm({ children, submit, action, done, cancel }: {
  children?: ReactNode; submit: (data: FormData) => Promise<void>; action: string; done: () => void; cancel?: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function handle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setError('')
    setBusy(true)
    try {
      await submit(form)
      done()
    } catch (failure) {
      setError(message(failure))
    } finally {
      setBusy(false)
    }
  }
  return <form onSubmit={handle} className="action-form">
    <fieldset disabled={busy}>{children}</fieldset>
    <Feedback error={error} />
    <div className="form-actions">
      {cancel && <button type="button" className="button secondary" onClick={cancel} disabled={busy}>Voltar</button>}
      <button type="submit" className="button primary" disabled={busy}>{busy ? 'Salvando…' : action}</button>
    </div>
  </form>
}

type Option = { id: number; name: string; sku?: string }
export function Picker({ path, label, name }: { path: string; label: string; name: string }) {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<Option>()
  const { data, error, loading } = useResource<Page<Option>>(listUrl(path, page, query, { size: '8' }))
  const options = data?.items ?? []
  return <div className="picker">
    <label><span>{label}</span>
      <select name={name} required value={selected?.id ?? ''} onChange={event => {
        setSelected(options.find(item => String(item.id) === event.target.value))
      }}>
        <option value="">Selecione</option>
        {selected && !options.some(item => item.id === selected.id) &&
          <option value={selected.id}>{selected.name}{selected.sku && ' · ' + selected.sku}</option>}
        {options.map(item => <option key={item.id} value={item.id}>{item.name}{item.sku && ' · ' + item.sku}</option>)}
      </select>
    </label>
    <label className="search picker-search"><Search size={16} />
      <input aria-label={'Filtrar opções de ' + label.toLowerCase()} type="search" placeholder="Filtrar opções"
        value={query} onChange={event => { setQuery(event.target.value); setPage(0) }} />
    </label>
    <Feedback loading={loading} error={error} empty={data && options.length === 0 ? 'Nenhuma opção encontrada.' : undefined} />
    {data && (page > 0 || data.hasNext) && <Pager page={page} hasNext={data.hasNext} change={setPage} />}
  </div>
}

export function TextField({ label, name, max }: { label: string; name: string; max: number }) {
  return <label><span>{label}</span><input name={name} required maxLength={max} /></label>
}

export function Quantity({ label, name, min = 1, max = 2147483647, initial, required = true }: {
  label: string; name: string; min?: number; max?: number; initial?: number; required?: boolean
}) {
  return <label><span>{label}</span>
    <input type="number" name={name} min={min} max={max} step={1} defaultValue={initial} required={required} />
  </label>
}
