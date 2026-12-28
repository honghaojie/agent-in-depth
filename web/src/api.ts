export const roles = { author: '作者', reviewer: '复核员', reader: '读者' }
export const labels = {
  WAITING_REVIEW: '待复核', WAITING_APPROVAL: '待审批', APPROVED: '已批准',
  PUBLISHED: '已发布', REJECTED: '已拒绝', CANCELLED: '已取消',
}
export const actions = { review: '复核', approve: '批准', reject: '拒绝', cancel: '取消任务' }
export type Actor = keyof typeof roles
export type Status = keyof typeof labels
export type Action = keyof typeof actions
type Space = 'lab' | 'review' | 'shared'
export interface Publication { taskId: string; report: unknown }
export interface Task {
  id: string; workspace: Space; status: Status; version: number
  report: unknown; review: unknown; operationId: string | null
}
export interface Snapshot {
  actor: Actor
  agents: {id: string; workspace: Space; capability: string; ready: boolean; epoch: number; expiresAt: string}[]
  tasks: Task[]
  events: {taskId: string; kind: string; at: string; detail: unknown}[]
}
export function allowed(actor: Actor, status: Status): Action[] {
  if (actor === 'reviewer' && status === 'WAITING_REVIEW') return ['review']
  if (actor === 'author') {
    if (status === 'WAITING_REVIEW') return ['cancel']
    if (status === 'WAITING_APPROVAL') return ['approve', 'reject', 'cancel']
  }
  return []
}
export async function request<T>(actor: Actor, path: string, body?: object): Promise<T> {
  const post = body !== undefined
  const result = await fetch(`/api/${path}`, {
    method: post ? 'POST' : 'GET',
    headers: { 'X-Demo-Actor': actor, ...(post && { 'Content-Type': 'application/json' }) },
    body: post ? JSON.stringify(body) : undefined,
    cache: 'no-store', signal: AbortSignal.timeout(100000),
  })
  if (!result.ok) {
    const error = await result.json().catch(() => null)
    throw new Error(error?.message || `请求失败（HTTP ${result.status}）`)
  }
  return result.json()
}
