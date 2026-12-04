import http from 'node:http';
import {readFile} from 'node:fs/promises';
import {fileURLToPath} from 'node:url';
import path from 'node:path';
const root=path.resolve(fileURLToPath(new URL('../',import.meta.url))), port=+(process.env.PORT||4187);
const types={'.html':'text/html','.mjs':'text/javascript','.js':'text/javascript','.css':'text/css','.json':'application/json','.webmanifest':'application/manifest+json','.svg':'image/svg+xml','.ttf':'font/ttf','.txt':'text/plain'};
http.createServer(async(req,res)=>{
  try{
    let url=new URL(req.url,'http://localhost');let pathname=decodeURIComponent(url.pathname);
    if(pathname.startsWith('/Ace-Card/'))pathname=pathname.slice('/Ace-Card'.length);
    if(pathname==='/')pathname='/index.html';
    const file=path.resolve(root,'.'+pathname);
    if(!file.startsWith(root+path.sep)&&file!==path.join(root,'index.html'))throw Error('Not found');
    const data=await readFile(file);res.writeHead(200,{'Content-Type':types[path.extname(file)]||'application/octet-stream','Cache-Control':'no-cache'});res.end(data);
  }catch{res.writeHead(404);res.end('Not found');}
}).listen(port,'127.0.0.1',()=>console.log(`Ace Card: http://127.0.0.1:${port}/Ace-Card/`));
