const path=require('path');
// puppeteer-core from the folder named by PUPPETEER_DIR (npm install puppeteer-core there), Chrome from CHROME_PATH
const puppeteer=require(path.join(process.env.PUPPETEER_DIR||__dirname,'node_modules/puppeteer-core'));
const wait=ms=>new Promise(r=>setTimeout(r,ms));
const OUT=process.env.SHOT_DIR||path.join(__dirname,'shots'); const PORT=process.argv[2]||process.env.AEM_PORT||4502;
require('fs').mkdirSync(OUT,{recursive:true});
async function open(opts={}) {
  const {width=1280,height=900,user=process.env.AEM_USER||'admin',password=process.env.AEM_PASSWORD||'admin',hash='',limit=150000}=opts;
  const timer=setTimeout(()=>{console.log('script time limit');process.exit(2)},limit);
  const browser=await puppeteer.launch({executablePath:process.env.CHROME_PATH||'/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',headless:true,protocolTimeout:60000});
  const page=await browser.newPage();
  await page.setViewport({width,height});
  await page.setExtraHTTPHeaders({Authorization:'Basic '+Buffer.from(user+':'+password).toString('base64')});
  const errors=[];
  page.on('pageerror',e=>errors.push('script: '+(e.stack||e.message).slice(0,400)));
  page.on('console',m=>{if(/unload is not allowed/.test(m.text()))return;if(m.type()==='error'||m.type()==='warning'&&/dept-audit/.test(m.text()))errors.push('console: '+m.text().slice(0,300))});
  page.on('response',r=>{if(r.status()>=400&&/dept-addons|audit/.test(r.url()))errors.push(r.status()+' '+r.url().replace(/^https?:\/\/[^/]+/,'').slice(0,160))});
  await page.goto('http://localhost:'+PORT+'/apps/dept-addons/consoles/component-audit.html'+hash,{waitUntil:'domcontentloaded',timeout:60000});
  if(opts.ready!==false){await page.waitForSelector(opts.ready||'.dept-audit-project',{timeout:60000}).catch(()=>console.log('not ready'))}
  await wait(2500);
  const shot=async(name,full=false)=>{ if(full){ // the AEM shell scrolls inside, so grow the window to the content
        const h=await page.evaluate(()=>{const a=document.getElementById('dept-audit');return a?Math.ceil(a.scrollHeight+140):900});
        await page.setViewport({width:page.viewport().width,height:Math.max(height,Math.min(h,4000))}); await wait(600);
        await page.screenshot({path:`${OUT}/${name}.png`}); await page.setViewport({width:page.viewport().width,height}); await wait(300);
      } else await page.screenshot({path:`${OUT}/${name}.png`}); console.log('shot',name); };
  const overflow=()=>page.evaluate(()=>{const w=document.documentElement.clientWidth;const out=[];for(const n of document.querySelectorAll('#dept-audit *')){if(!n.offsetParent)continue;const r=n.getBoundingClientRect();if(r.width&&(r.right>w+1||r.left<-1)&&!n.closest('coral-tooltip,coral-overlay,.dept-audit-sr,.dept-audit-scroll,coral-popover'))out.push((n.tagName+'.'+n.className).slice(0,80)+' '+Math.round(r.left)+'-'+Math.round(r.right));}const a=document.getElementById('dept-audit');return {doc:document.documentElement.scrollWidth-w,self:a?a.scrollWidth-a.clientWidth:0,out:out.slice(0,8)}});
  const $t=(sel)=>page.evaluate(s=>[...document.querySelectorAll(s)].map(n=>n.innerText.replace(/\n+/g,' | ')).join(' || '),sel);
  const done=async()=>{clearTimeout(timer);console.log('errors:',JSON.stringify([...new Set(errors)],null,1));await browser.close();process.exit(0)};
  return {browser,page,wait,shot,errors,overflow,$t,done};
}
const tab=(page,name)=>page.evaluate(n=>{const t=[...document.querySelectorAll('#dept-audit-tabs coral-tablist > coral-tab')].find(t=>t.innerText.trim().startsWith(n));t&&t.click();return !!t},name);
const tick=async(page,v)=>{await page.evaluate(v=>{const b=[...document.querySelectorAll('.dept-audit-project')].find(x=>x.value===v);b.scrollIntoView({block:'center'});b.querySelector('input').click()},v);await wait(1400)};
const visibleInputs=async page=>{const all=await page.$$('.dept-audit-folder input[role=combobox]');const out=[];for(const h of all){if(await h.evaluate(n=>!!n.offsetParent))out.push(h)}return out};
const setRow=async(page,i,value)=>{
  const inputs=await visibleInputs(page);
  await inputs[i].evaluate(n=>n.scrollIntoView({block:'center'}));
  await inputs[i].click({clickCount:3}); await page.keyboard.press('Backspace');
  await page.keyboard.type(value,{delay:25}); await wait(500);
  await page.keyboard.press('Escape'); await page.evaluate(()=>document.activeElement.blur()); await wait(1800);
};
const press=async(page,label)=>{const ok=await page.evaluate(l=>{const b=[...document.querySelectorAll('#dept-audit button, #dept-audit a')].find(b=>b.innerText.trim()===l&&b.offsetParent);if(b){b.scrollIntoView({block:'center'});b.click();return true}return false},label);await wait(900);return ok};
const addFolder=async(page,value)=>{await press(page,'Add folder');const n=(await visibleInputs(page)).length;if(value!==null){await setRow(page,n-1,value)}else{await wait(900)}};
module.exports={open,wait,tab,tick,setRow,press,addFolder};
