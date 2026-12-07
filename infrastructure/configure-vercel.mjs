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
 headers:[{source:'/sw.js',headers:[{key:'Cache-Control',value:'no-cache, max-age=0, must-revalidate'}]},{source:'/api/:path*',headers:[{key:'Cache-Control',value:'no-store'}]},{source:'/assets/:path*',headers:[{key:'Cache-Control',value:'public, max-age=31536000, immutable'}]},{source:'/(.*)',headers:[{key:'Strict-Transport-Security',value:'max-age=31536000'},{key:'X-Content-Type-Options',value:'nosniff'},{key:'Referrer-Policy',value:'strict-origin-when-cross-origin'},{key:'Permissions-Policy',value:'camera=(self), microphone=(), geolocation=(), usb=(self), bluetooth=(self)'},{key:'Content-Security-Policy',value:"default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self'; img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"}]}],
}
await writeFile(new URL('../vercel.json',import.meta.url),JSON.stringify(config,null,2)+'\n')
console.log('Created vercel.json. Review backend routing and cookie forwarding before deploying.')
