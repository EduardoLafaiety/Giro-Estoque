import { useRef, useState } from 'react'
import { PackageCheck, Plus, Trash2 } from 'lucide-react'
import { ApiError, formatDate, formatNumber, orderLabels, post, useResource, type Order, type OrderDetail, type OrderStatus } from './api'
import { ActionForm, Dialog, Feedback, Listing, Panel, Picker, Primary, Quantity, Table } from './ui'

type OrderProps = { manager: boolean; notify: (text: string) => void }

function StatusBadge({ status }: { status: OrderStatus }) {
  const colors: Record<OrderStatus, string> = {
    RASCUNHO: 'neutral', EMITIDO: 'blue', PARCIALMENTE_RECEBIDO: 'amber', RECEBIDO: 'teal', CANCELADO: 'neutral',
  }
  return <span className={'badge ' + colors[status]}>{orderLabels[status]}</span>
}

export function Orders({ manager, notify }: OrderProps) {
  const [status, setStatus] = useState<OrderStatus | ''>('')
  const [creating, setCreating] = useState(false)
  return <>
    <div className="page-heading"><div><h1>Pedidos de compra</h1><p>Acompanhe os pedidos da emissão à última entrega.</p></div>
      {manager && <Primary icon={<Plus size={19} />} onClick={() => setCreating(true)}>Novo pedido</Primary>}
    </div>
    <section className="panel">
      <Listing<Order> path="/orders" revision={0} placeholder="Buscar fornecedor ou número do pedido"
        filters={status ? { status } : {}} empty="Nenhum pedido encontrado."
        filter={<select aria-label="Situação do pedido" value={status} onChange={event => setStatus(event.target.value as OrderStatus | '')}>
          <option value="">Todas as situações</option>
          {Object.entries(orderLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>}
        headers={['Pedido', 'Fornecedor', 'Situação', 'Criado em', 'Detalhes']}
        render={order => <tr key={order.id}>
          <td><strong>#{order.id}</strong></td><td>{order.supplierName}</td><td><StatusBadge status={order.status} /></td>
          <td className="numeric">{formatDate(order.createdAt)}</td>
          <td><a className="text-action" href={'#/pedidos/' + order.id}>Abrir pedido<span className="sr-only"> #{order.id}</span></a></td>
        </tr>} />
    </section>
    {creating && <NewOrder close={() => setCreating(false)} notify={notify} />}
  </>
}

function NewOrder({ close, notify }: { close: () => void; notify: OrderProps['notify'] }) {
  const [lines, setLines] = useState([0])
  const nextLine = useRef(1)
  const newOrder = useRef<number>(0)
  return <Dialog title="Novo pedido de compra" close={close}>
    <ActionForm action="Salvar rascunho" cancel={close} submit={async data => {
      const items = lines.map(line => ({
        productId: Number(data.get('product-' + line)), quantity: Number(data.get('quantity-' + line)),
      }))
      const saved = await post<{ id: number }>('/orders', { supplierId: Number(data.get('supplier')), items })
      newOrder.current = saved.id
    }} done={() => {
      close(); notify('Pedido criado em rascunho.'); window.location.hash = '#/pedidos/' + newOrder.current
    }}>
      <Picker label="Fornecedor" path="/suppliers" name="supplier" />
      <div className="order-lines">
        {lines.map((line, index) => <div className="order-line" key={line}>
          <Picker label={'Produto do item ' + (index + 1)} path="/products" name={'product-' + line} />
          <div><Quantity label="Quantidade pedida" name={'quantity-' + line} initial={1} />
            {lines.length > 1 && <button type="button" className="text-action remove" onClick={() => setLines(lines.filter(value => value !== line))}>
              <Trash2 size={15} /> Remover item {index + 1}
            </button>}</div>
        </div>)}
      </div>
      <button type="button" className="button secondary" disabled={lines.length >= 100}
        onClick={() => { const id = nextLine.current++; setLines([...lines, id]) }}><Plus size={17} /> Adicionar item</button>
    </ActionForm>
  </Dialog>
}

export function OrderPage({ manager, notify, id }: OrderProps & { id: string }) {
  const retry = useRef<{ payload: string; key: string } | undefined>(undefined)
  const [revision, setRevision] = useState(0)
  const [action, setAction] = useState<'issue' | 'cancel' | 'receive'>()
  const { data, loading, error } = useResource<OrderDetail>('/orders/' + id, revision)
  const close = () => setAction(undefined)
  const done = (text: string) => { close(); setRevision(value => value + 1); notify(text) }
  const status = data?.order.status
  const receiving = status === 'EMITIDO' || status === 'PARCIALMENTE_RECEBIDO'
  const canCancel = status === 'RASCUNHO' || status === 'EMITIDO'
  return <>
    <a href="#/pedidos" className="text-action back">Voltar aos pedidos</a>
    <div className="page-heading"><div><h1>Pedido #{id}</h1>
      {data && <p>{data.order.supplierName} · Criado por {data.order.createdBy} em {formatDate(data.order.createdAt)}</p>}</div>
      <div className="heading-actions">
        {manager && canCancel && <button className="button secondary" onClick={() => setAction('cancel')}>Cancelar pedido</button>}
        {manager && status === 'RASCUNHO' && <button className="button primary" onClick={() => setAction('issue')}>Emitir pedido</button>}
        {receiving && <Primary icon={<PackageCheck size={19} />} onClick={() => setAction('receive')}>Registrar recebimento</Primary>}
      </div>
    </div>
    <Feedback loading={loading} error={error} />
    {data && <Panel title="Itens do pedido" action={<StatusBadge status={data.order.status} />}>
      <Table headers={['Produto', 'Unidade', 'Pedidas', 'Recebidas', 'Pendentes']}>
        {data.items.map(item => <tr key={item.id}><td><strong>{item.productName}</strong><small>{item.sku}</small></td>
          <td>{item.unit}</td><td className="numeric">{formatNumber(item.ordered)}</td>
          <td className="numeric">{formatNumber(item.received)}</td><td className="numeric">{formatNumber(item.pending)}</td></tr>)}
      </Table>
    </Panel>}
    {data && action === 'receive' && <ReceiptForm data={data} close={close} done={() => done('Recebimento registrado.')} submit={async items => {
      const payload = JSON.stringify(items)
      if (retry.current?.payload !== payload) retry.current = { payload, key: crypto.randomUUID() }
      await post('/orders/' + id + '/receipts', { items }, retry.current.key)
      retry.current = undefined
    }} />}
    {action && action !== 'receive' && <Dialog title={action === 'issue' ? 'Emitir pedido' : 'Cancelar pedido'} close={close}>
      <ActionForm action={action === 'issue' ? 'Confirmar emissão' : 'Confirmar cancelamento'} cancel={close}
        submit={() => post('/orders/' + id + '/' + action)}
        done={() => done(action === 'issue' ? 'Pedido emitido.' : 'Pedido cancelado.')}>
        <p>{action === 'issue' ? 'O pedido ficará disponível para registrar entregas.' : 'Confirme o cancelamento do pedido #' + id + '.'}</p>
      </ActionForm>
    </Dialog>}
  </>
}

function ReceiptForm({ data, close, done, submit }: {
  data: OrderDetail; close: () => void; done: () => void;
  submit: (items: { itemId: number; quantity: number }[]) => Promise<void>
}) {
  const pending = data.items.filter(item => item.pending > 0)
  return <Dialog title="Registrar recebimento" close={close}>
    <ActionForm action="Confirmar recebimento" cancel={close} done={done} submit={async form => {
      const items = pending.map(item => ({ itemId: item.id, quantity: Number(form.get('item-' + item.id)) }))
        .filter(item => item.quantity > 0)
      if (!items.length) throw new ApiError(400, 'Informe a quantidade recebida de pelo menos um item.')
      await submit(items)
    }}>
      <p className="form-note">Informe as quantidades desta entrega. Deixe em branco os itens que ainda não chegaram.</p>
      {pending.map(item => <Quantity key={item.id} name={'item-' + item.id} required={false} max={item.pending}
        label={item.productName + ' (' + item.pending + ' ' + item.unit + ' pendentes)'} />)}
    </ActionForm>
  </Dialog>
}
