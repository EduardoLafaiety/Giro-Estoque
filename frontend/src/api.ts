import { useEffect, useState } from 'react'

export type Product = { id: number; sku: string; name: string; unit: string; minimum: number; balance: number; lowStock: boolean }
export type Supplier = { id: number; name: string; contact: string }
export type Role = 'GERENTE' | 'OPERADOR'
export type User = { username: string; role: Role }
export const orderLabels = {
  RASCUNHO: 'Rascunho', EMITIDO: 'Emitido', PARCIALMENTE_RECEBIDO: 'Parcialmente recebido',
  RECEBIDO: 'Recebido', CANCELADO: 'Cancelado',
}
export type OrderStatus = keyof typeof orderLabels
export const movementLabels = { ENTRADA: 'Entrada', SAIDA: 'Saída', AJUSTE: 'Ajuste' }
export type MovementType = keyof typeof movementLabels
export type Order = { id: number; supplierId: number; supplierName: string; status: OrderStatus; createdAt: string; createdBy: string }
export type OrderItem = { id: number; productId: number; sku: string; productName: string; unit: string; ordered: number; received: number; pending: number }
export type OrderDetail = { order: Order; items: OrderItem[] }
export type Movement = {
  id: number; productId: number; sku: string; productName: string; type: MovementType; quantity: number;
  reason: string; responsible: string; createdAt: string; orderId: number | null; receiptId: number | null; orderItemId: number | null;
}
export type Page<T> = { items: T[]; page: number; size: number; hasNext: boolean }
export type Overview = {
  products: number; lowStock: number; openOrders: number; movements: number; needRestock: Product[]; recentMovements: Movement[];
}

export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message) }
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch('/api' + path, init)
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    throw new ApiError(response.status, body?.message ?? 'Ocorreu um erro. Tente novamente.')
  }
  return response.status === 204 ? undefined as T : response.json()
}

async function csrf() {
  const { token, headerName } = await api<{ token: string; headerName: string }>('/csrf')
  return { [headerName]: token }
}

export async function post<T = void>(path: string, data?: unknown, key?: string): Promise<T> {
  const headers = await csrf()
  if (key) headers['Idempotency-Key'] = key
  if (data !== undefined) headers['Content-Type'] = 'application/json'
  return api<T>(path, { method: 'POST', headers, body: data === undefined ? undefined : JSON.stringify(data) })
}

export async function login(username: string, password: string) {
  await api('/login', { method: 'POST', headers: await csrf(), body: new URLSearchParams({ username, password }) })
  return api<User>('/me')
}

export function message(error: unknown) {
  return error instanceof ApiError ? error.message : 'Falha de conexão. Tente novamente.'
}

export function useResource<T>(path: string, revision = 0) {
  const [result, setResult] = useState<{ path: string; revision: number; data?: T; error?: string }>()
  useEffect(() => {
    const controller = new AbortController()
    api<T>(path, { signal: controller.signal }).then(data => {
      if (!controller.signal.aborted) setResult({ path, revision, data })
    }).catch(error => {
      if (!controller.signal.aborted) setResult({ path, revision, error: message(error) })
    })
    return () => controller.abort()
  }, [path, revision])
  const current = result?.path === path && result.revision === revision ? result : undefined
  return { data: current?.data, error: current?.error, loading: !current }
}

export function listUrl(path: string, page: number, q: string, filters: Record<string, string> = {}) {
  return path + '?' + new URLSearchParams({ page: String(page), q, ...filters })
}

export const formatNumber = new Intl.NumberFormat('pt-BR').format
const dateTime = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short', timeStyle: 'short', timeZone: 'America/Sao_Paulo',
})
export const formatDate = (value: string) => dateTime.format(new Date(value))
