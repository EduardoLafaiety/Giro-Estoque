import { useState } from 'react'
import { Archive, Plus, SlidersHorizontal, Truck } from 'lucide-react'
import { formatDate, formatNumber, movementLabels, post, type Movement, type MovementType, type Product, type Supplier } from './api'
import { MovementIcon, SignedQuantity } from './Overview'
import { ActionForm, Dialog, Listing, Picker, Primary, Quantity, TextField } from './ui'

type SectionProps = { manager: boolean; notify: (text: string) => void }

export function Products({ manager, notify, initialLow }: SectionProps & { initialLow: boolean }) {
  const [low, setLow] = useState(initialLow)
  const [creating, setCreating] = useState(false)
  const [revision, setRevision] = useState(0)
  const close = () => setCreating(false)
  return <>
    <div className="page-heading"><div><h1>Produtos</h1><p>Consulte os saldos e acompanhe os limites de reposição.</p></div>
      {manager && <Primary icon={<Plus size={19} />} onClick={() => setCreating(true)}>Novo produto</Primary>}
    </div>
    <section className="panel">
      <Listing<Product> path="/products" revision={revision} filters={{ low: String(low) }}
        placeholder="Buscar por nome ou SKU" empty="Nenhum produto encontrado."
        filter={<label className="checkbox"><input type="checkbox" checked={low} onChange={e => setLow(e.target.checked)} /> Apenas para repor</label>}
        headers={['Produto', 'Unidade', 'Saldo', 'Mínimo', 'Situação', 'Histórico']}
        render={product => <tr key={product.id}>
          <td><div className="cell-item"><span className="product-icon"><Archive size={17} /></span>
            <div><strong>{product.name}</strong><small>{product.sku}</small></div></div></td>
          <td>{product.unit}</td><td className="numeric">{formatNumber(product.balance)}</td>
          <td className="numeric">{formatNumber(product.minimum)}</td>
          <td><span className={'badge ' + (product.lowStock ? 'amber' : 'teal')}>{product.lowStock ? 'Repor' : 'Em dia'}</span></td>
          <td><a className="text-action" href={'#/movimentacoes/' + product.id}>Ver movimentos<span className="sr-only"> de {product.name}</span></a></td>
        </tr>} />
    </section>
    {creating && <Dialog title="Novo produto" close={close}>
      <ActionForm action="Cadastrar produto" cancel={close} done={() => {
        close(); setRevision(value => value + 1); notify('Produto cadastrado.')
      }} submit={data => post('/products', {
        sku: data.get('sku'), name: data.get('name'), unit: data.get('unit'), minimum: Number(data.get('minimum')),
      })}>
        <TextField label="Nome do produto" name="name" max={120} />
        <TextField label="SKU" name="sku" max={50} />
        <div className="form-grid"><TextField label="Unidade (ex.: un, pct, kg)" name="unit" max={30} />
          <Quantity label="Estoque mínimo" name="minimum" min={0} initial={0} /></div>
      </ActionForm>
    </Dialog>}
  </>
}

export function Suppliers({ manager, notify }: SectionProps) {
  const [creating, setCreating] = useState(false)
  const [revision, setRevision] = useState(0)
  const close = () => setCreating(false)
  return <>
    <div className="page-heading"><div><h1>Fornecedores</h1><p>Organize os contatos usados nos pedidos de compra.</p></div>
      {manager && <Primary icon={<Plus size={19} />} onClick={() => setCreating(true)}>Novo fornecedor</Primary>}
    </div>
    <section className="panel">
      <Listing<Supplier> path="/suppliers" revision={revision} placeholder="Buscar por nome ou contato"
        empty="Nenhum fornecedor encontrado." headers={['Fornecedor', 'Contato']}
        render={supplier => <tr key={supplier.id}>
          <td><div className="cell-item"><span className="product-icon"><Truck size={17} /></span><strong>{supplier.name}</strong></div></td>
          <td>{supplier.contact}</td>
        </tr>} />
    </section>
    {creating && <Dialog title="Novo fornecedor" close={close}>
      <ActionForm action="Cadastrar fornecedor" cancel={close} done={() => {
        close(); setRevision(value => value + 1); notify('Fornecedor cadastrado.')
      }} submit={data => post('/suppliers', { name: data.get('name'), contact: data.get('contact') })}>
        <TextField label="Nome do fornecedor" name="name" max={120} />
        <TextField label="Contato (e-mail ou telefone)" name="contact" max={160} />
      </ActionForm>
    </Dialog>}
  </>
}

export function Movements({ manager, notify, productId }: SectionProps & { productId: string }) {
  const [type, setType] = useState<MovementType | ''>('')
  const [form, setForm] = useState<'withdrawals' | 'adjustments'>()
  const [revision, setRevision] = useState(0)
  const close = () => setForm(undefined)
  return <>
    <div className="page-heading"><div><h1>Movimentações</h1><p>Acompanhe a origem e o responsável por cada alteração no saldo.</p></div>
      <div className="heading-actions">
        {manager && <button className="button secondary" onClick={() => setForm('adjustments')}><SlidersHorizontal size={17} /> Ajustar estoque</button>}
        <Primary icon={<Plus size={19} />} onClick={() => setForm('withdrawals')}>Registrar saída</Primary>
      </div>
    </div>
    <section className="panel">
      <Listing<Movement> path="/movements" revision={revision}
        filters={{ ...(type ? { type } : {}), ...(productId ? { productId } : {}) }}
        placeholder="Buscar produto, SKU ou responsável" empty="Nenhuma movimentação encontrada."
        filter={<><select aria-label="Tipo de movimento" value={type} onChange={e => setType(e.target.value as MovementType | '')}>
          <option value="">Todos os tipos</option>
          {Object.entries(movementLabels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>{productId && <a className="text-action" href="#/movimentacoes">Mostrar todos os produtos</a>}</>}
        headers={['Movimento', 'Quantidade', 'Motivo e origem', 'Responsável', 'Data']}
        render={movement => <tr key={movement.id}>
          <td><div className="cell-item"><MovementIcon movement={movement} /><div><strong>{movement.productName}</strong>
            <small>{movementLabels[movement.type]} · {movement.sku}</small></div></div></td>
          <td><SignedQuantity movement={movement} /></td>
          <td>{movement.reason}
            {movement.orderId && <small><a className="text-action" href={'#/pedidos/' + movement.orderId}>Pedido #{movement.orderId}</a>
              {' · Recebimento #' + movement.receiptId + ' · Item #' + movement.orderItemId}</small>}</td>
          <td>{movement.responsible}</td><td className="numeric">{formatDate(movement.createdAt)}</td>
        </tr>} />
    </section>
    {form && <Dialog title={form === 'withdrawals' ? 'Registrar saída' : 'Ajustar estoque'} close={close}>
      <ActionForm action={form === 'withdrawals' ? 'Registrar saída' : 'Registrar ajuste'} cancel={close} done={() => {
        notify(form === 'withdrawals' ? 'Saída registrada.' : 'Ajuste registrado.'); close(); setRevision(value => value + 1)
      }} submit={data => post('/movements/' + form, {
        productId: Number(data.get('productId')), quantity: Number(data.get('quantity')), reason: data.get('reason'),
      })}>
        <Picker path="/products" label="Produto" name="productId" />
        <Quantity label={form === 'withdrawals' ? 'Quantidade retirada' : 'Variação do saldo (positiva ou negativa)'}
          name="quantity" min={form === 'withdrawals' ? 1 : -2147483648} />
        <TextField label="Motivo" name="reason" max={240} />
      </ActionForm>
    </Dialog>}
  </>
}
