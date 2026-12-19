const key='ritmo27-v1'
self.oninstall=e=>e.waitUntil(caches.open(key).then(c=>c.addAll(['./','./index.html','./icon.svg','./manifest.webmanifest'])))
self.onfetch=e=>{if(e.request.url.startsWith(self.registration.scope)&&e.request.method==='GET')e.respondWith(fetch(e.request).catch(async()=>await (await caches.open(key)).match(e.request,{ignoreSearch:true})||Response.error()))}
