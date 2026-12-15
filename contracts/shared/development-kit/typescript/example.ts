import {homeCare, type Transport, type Draft} from './client'

// 真实页面使用 homeCare(apiRequest)，apiRequest 从 @shell/api/client 引入。
export async function previewThenSubmit(http: Transport, draft: Draft, requestId: string,
    confirm: (amount: number) => Promise<boolean>) {
  const api = homeCare(http)
  const {data: quote} = await api.quote(draft)
  if (!await confirm(quote.amount)) return
  return api.reserve({...draft, items: quote.items, requestId})
}
