import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
export default defineConfig({
 plugins: [react(), tailwindcss(), {
  name: 'dukaan-offline-shell',
  generateBundle(_options,bundle){
   const files=['/','/index.html','/favicon.svg','/icon-192.png','/icon-512.png','/manifest.webmanifest',...Object.keys(bundle).map(f=>`/${f}`)]
   const version=`dukaan-shell-${Date.now()}`
   this.emitFile({type:'asset',fileName:'sw.js',source:`const NAME=${JSON.stringify(version)};const FILES=${JSON.stringify(files)};
self.addEventListener('install',event=>event.waitUntil(caches.open(NAME).then(cache=>cache.addAll(FILES))));
self.addEventListener('activate',event=>event.waitUntil(caches.keys().then(names=>Promise.all(names.filter(n=>n.startsWith('dukaan-shell-')&&n!==NAME).map(n=>caches.delete(n))))));
self.addEventListener('fetch',event=>{const url=new URL(event.request.url);if(event.request.method!=='GET'||url.origin!==self.location.origin||url.pathname.startsWith('/api/'))return;if(event.request.mode==='navigate'){event.respondWith(fetch(event.request).catch(()=>caches.open(NAME).then(c=>c.match('/index.html'))));return;}if(FILES.includes(url.pathname)){event.respondWith(caches.open(NAME).then(async cache=>(await cache.match(url.pathname,{ignoreVary:true}))||fetch(event.request)));}});
// No credentials, API responses or financial records are stored in CacheStorage.
`})
  }
 }],
 server: {
  host: '0.0.0.0',
  allowedHosts: ['.e2b.app'],
  proxy: { '/api': { target: process.env.API_PROXY_TARGET || 'http://127.0.0.1:8080', changeOrigin: true } },
 },
 preview: { host: '0.0.0.0', allowedHosts: ['.e2b.app'] },
})
