import { writeFile } from 'node:fs/promises'
let origin
try {
 const url = new URL(process.env.API_ORIGIN || '')
 if(url.protocol!=='https:' || url.username || url.password || url.pathname!=='/' || url.search || url.hash || /^(localhost|127\.|\[?::1)/i.test(url.hostname)) throw new Error()
 origin=url.origin
} catch { console.error('Set API_ORIGIN to your public HTTPS backend origin, without credentials, a path, or query parameters.'); process.exit(1) }
const config={
 buildCommand:'npm run build',outputDirectory:'apps/web/dist',
 rewrites:[{source:'/api/:path*',destination:`${origin}/api/:path*`},{source:'/:path*',destination:'/index.html'}],
 headers:[{source:'/(.*)',headers:[{key:'X-Content-Type-Options',value:'nosniff'},{key:'Referrer-Policy',value:'strict-origin-when-cross-origin'},{key:'Permissions-Policy',value:'camera=(self), microphone=(), geolocation=(), usb=(self), bluetooth=(self)'},{key:'Content-Security-Policy',value:"default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self'; img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"}]}],
}
await writeFile(new URL('../vercel.json',import.meta.url),JSON.stringify(config,null,2)+'\n')
console.log('Created vercel.json. Review backend routing and cookie forwarding before deploying.')
