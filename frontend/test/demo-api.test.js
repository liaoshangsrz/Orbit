import test from 'node:test'
import assert from 'node:assert/strict'
import { Readable } from 'node:stream'
import { createDemoMiddleware } from '../demo-api.js'

const now = new Date(2027, 0, 1)
function client() {
  const middleware = createDemoMiddleware(now)
  return async (url, method='GET', body) => {
    const req = Readable.from(body ? [JSON.stringify(body)] : [])
    req.url=url; req.method=method
    let result
    const res={ statusCode:0,setHeader(){},end(raw){result=JSON.parse(raw)} }
    await middleware(req,res,()=>{throw Error('missing demo endpoint')})
    return {status:res.statusCode,body:result}
  }
}

test('demo fixture supports auth, lists, isolated task creation, completion and deletion', async () => {
  const request=client()
  assert.equal((await request('/api/auth/state')).body.authed,true)
  assert.equal((await request('/api/todos')).body.length,6)
  const created=await request('/api/todos','POST',{calendarId:1,title:'新增测试',location:'图书馆',notes:'保留备注',dueDate:'2027-01-02',done:false})
  assert.equal(created.status,200)
  const id=created.body.id
  const completed=await request(`/api/todos/${id}/completion`,'PATCH',{done:true})
  assert.equal(completed.body.done,true)
  assert.equal(completed.body.location,'图书馆')
  assert.equal(completed.body.notes,'保留备注')
  await request(`/api/todos/${id}`,'DELETE')
  assert.equal((await request('/api/todos')).body.length,6)
  assert.equal((await client()('/api/todos')).body.length,6)
})

test('demo all-day event overlaps its date and unsupported connections remain disabled', async () => {
  const request=client()
  const event=await request('/api/events','POST',{calendarId:10,summary:'全天复习',allDay:true,allDayStart:'2027-01-01',allDayEnd:'2027-01-02'})
  assert.equal(event.status,200)
  const from=new Date(2027,0,1).getTime(), to=new Date(2027,0,2).getTime()
  const list=await request(`/api/events?from=${from}&to=${to}`)
  assert.ok(list.body.some(e=>e.eventId===event.body.eventId))
  assert.equal((await request('/api/caldav/connect','POST',{})).status,501)
})
