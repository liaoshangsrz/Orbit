// Development-only fixture API. Never included in the deployed frontend bundle.
import { dayKey, addDays, isDateKey } from './src/planner.js'

export function orbitDemo() {
  return { name:'orbit-local-demo', apply:'serve', configureServer(server) { server.middlewares.use(createDemoMiddleware()) } }
}

export function createDemoMiddleware(now=new Date()) {
  const date=addDays(now,0), today=dayKey(date)
  const calendars=[{id:1,name:'学习',color:'#4265e4',visible:true},{id:2,name:'个人',color:'#159b83',visible:true}]
  const eventCalendars=[{id:10,name:'学习日历',color:'#4265e4',visible:true},{id:11,name:'生活',color:'#159b83',visible:true}]
  let nextId=7, nextEvent=105
  const stamp=(d,h,m=0)=>new Date(d.getFullYear(),d.getMonth(),d.getDate(),h,m).getTime()
  const task=(id,c,title,dueDate,dueTime=null,done=false,notes='',priority=0)=>({id,calendarId:c.id,calendarName:c.name,color:c.color,title,dueDate,dueTime,done,notes,priority})
  let todos=[task(1,calendars[0],'复习 Java 快读快写',today,'10:00',true),task(2,calendars[0],'独立完成模拟队列',today,'18:00',false,'测试空队列及边界情况',1),task(3,calendars[0],'数据结构错题复盘',today,'21:00'),task(4,calendars[1],'阅读 20 分钟',dayKey(addDays(date,-1))),task(5,calendars[0],'学习优先队列',dayKey(addDays(date,1))),task(6,calendars[0],'完成本周小测',dayKey(addDays(date,3)))]
  const timed=(id,c,summary,d,h,m,endH,endM)=>({eventId:id,calendarId:c.id,calendarName:c.name,color:c.color,summary,start:stamp(d,h,m),end:stamp(d,endH,endM),allDay:false,recurring:false})
  const dateMs=value=>{const [y,m,d]=value.split('-').map(Number);return new Date(y,m-1,d).getTime()}
  const normalizeEvent=(body,id,c)=>{
    if(!body.summary?.trim()) throw Error('日程标题为空')
    if(body.allDay){if(!isDateKey(body.allDayStart)||!isDateKey(body.allDayEnd)||body.allDayEnd<=body.allDayStart)throw Error('日程日期无效');body.start=dateMs(body.allDayStart);body.end=dateMs(body.allDayEnd)}
    if(!Number.isFinite(body.start)||!Number.isFinite(body.end)||body.end<=body.start)throw Error('日程时间无效')
    return {...body,eventId:id,calendarName:c.name,color:c.color}
  }
  let events=[timed(101,eventCalendars[0],'算法练习',date,14,0,15,30),timed(102,eventCalendars[1],'散步',date,18,30,19,0),timed(103,eventCalendars[0],'阅读课程课件',addDays(date,1),10,0,11,0),timed(104,eventCalendars[0],'周复盘',addDays(date,3),20,0,21,0)]
  let lastSyncAt=Date.now()
  const status=()=>({connected:true,todoConnected:true,syncing:false,lastSyncAt,calendars:eventCalendars,todoCalendars:calendars})
  return async function demo(req,res,next) {
    const url=new URL(req.url,'http://localhost'), path=url.pathname, method=req.method
    if (!path.startsWith('/api/')) return next()
    function reply(code,data) {res.statusCode=code;res.setHeader('Content-Type','application/json; charset=utf-8');res.setHeader('Cache-Control','no-store');res.end(JSON.stringify(data))}
    async function read(){let raw='';for await(const chunk of req){raw+=chunk;if(raw.length>200000)throw Error('请求过大')}return JSON.parse(raw||'{}')}
    try {
      if(path==='/api/auth/state') return reply(200,{setup:true,authed:true})
      if(path==='/api/caldav/status') return reply(200,status())
      if(path==='/api/sync'&&method==='POST'){lastSyncAt=Date.now();return reply(200,status())}
      if(path==='/api/todos'&&method==='GET')return reply(200,todos)
      if(path==='/api/events'&&method==='GET'){const from=Number(url.searchParams.get('from')),to=Number(url.searchParams.get('to'));return reply(200,events.filter(e=>e.start<to&&e.end>from))}
      if(path==='/api/todos'&&method==='POST'){
        const body=await read(),c=calendars.find(c=>c.id===body.calendarId)
        if(!c||!body.title?.trim())return reply(400,{error:'请选择列表并输入标题'})
        const created={...body,id:nextId++,calendarName:c.name,color:c.color,done:!!body.done};todos.push(created);return reply(200,created)
      }
      const completion=path.match(/^\/api\/todos\/(\d+)\/completion$/)
      if(completion&&method==='PATCH'){const t=todos.find(t=>t.id===Number(completion[1])),b=await read();if(!t)return reply(404,{error:'任务不存在'});if(typeof b.done!=='boolean')return reply(400,{error:'缺少完成状态'});t.done=b.done;return reply(200,t)}
      const todo=path.match(/^\/api\/todos\/(\d+)$/)
      if(todo){const id=Number(todo[1]),i=todos.findIndex(t=>t.id===id);if(i<0)return reply(404,{error:'任务不存在'});if(method==='DELETE'){todos.splice(i,1);return reply(200,{ok:true})}if(method==='PUT'){const body=await read(),c=calendars.find(c=>c.id===body.calendarId);if(!c||!body.title?.trim())return reply(400,{error:'标题或列表无效'});todos[i]={...body,id,calendarName:c.name,color:c.color};return reply(200,todos[i])}}
      if(path==='/api/events'&&method==='POST'){const body=await read(),c=eventCalendars.find(c=>c.id===body.calendarId);if(!c||!body.summary?.trim())return reply(400,{error:'日程信息不完整'});const event=normalizeEvent(body,nextEvent++,c);events.push(event);return reply(200,event)}
      const event=path.match(/^\/api\/events\/(\d+)$/)
      if(event){const id=Number(event[1]),i=events.findIndex(e=>e.eventId===id);if(i<0)return reply(404,{error:'日程不存在'});if(method==='DELETE'){events.splice(i,1);return reply(200,{ok:true})}if(method==='PUT'){const body=await read(),c=eventCalendars.find(c=>c.id===body.calendarId);if(!c)return reply(400,{error:'日历无效'});events[i]=normalizeEvent(body,id,c);return reply(200,events[i])}}
      return reply(501,{error:'本地演示模式不连接真实日历服务'})
    }catch{return reply(400,{error:'请求无效'})}
  }
}
