import {homeCare, type Transport} from './client'

// 仅供开发包运行的 transport，检查编码、分页和接口路径。
const seen: string[] = []
const fake: Transport = async <T>(path: string) => {
  seen.push(path)
  return {data: {} as T, traceId: 'fixture', message: 'OK'}
}
async function smoke() {
  const api = homeCare(fake)
  await api.orders({status: 'PENDING_VISIT', page: 2})
  await api.decide('change/A', {approved: true})
  if (seen[0] !== '/api/m3/orders?status=PENDING_VISIT&page=2'
    || seen[1] !== '/api/m4/changes/change%2FA/decision') throw Error('URL mismatch')
  console.log('PASS TypeScript strict and request routing')
}
void smoke()
