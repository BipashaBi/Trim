const toggle = document.querySelector('.toggle')
const expand = value => toggle.setAttribute('aria-expanded',value)
toggle?.addEventListener('click',()=>expand(toggle.getAttribute('aria-expanded')!=='true'))
document.querySelector('nav')?.addEventListener('click',()=>expand(false))
document.addEventListener('keydown',e=>{
 if(e.key==='Escape' && toggle?.getAttribute('aria-expanded')==='true'){expand(false);toggle.focus()}
})
document.addEventListener('click',async e=>{
 const button=e.target.closest('[data-copy]')
 if(!button) return
 try {
  await navigator.clipboard.writeText(button.dataset.copy)
  button.textContent='Copied!'
  setTimeout(()=>button.textContent='Copy',2200)
 } catch { window.prompt('Copy this link',button.dataset.copy) }
})
const form=document.querySelector('#shorten')
form?.addEventListener('submit',async event=>{
 event.preventDefault()
 const box=document.querySelector('#feedback')
 const button=form.querySelector('button')
 button.disabled=true
 try {
  const response=await fetch(form.action,{method:'POST',body:new URLSearchParams(new FormData(form))})
  const html=new DOMParser().parseFromString(await response.text(),'text/html')
  const result=html.querySelector('#feedback')
  if(!result) throw new Error()
  box.replaceChildren(...result.childNodes)
  if(response.ok) form.reset()
 } catch {box.textContent='Could not create the link. Refresh the page and try again.'}
 finally {button.disabled=false}
})
document.querySelectorAll('[data-confirm]').forEach(form=>form.addEventListener('submit',event=>{
 if(!confirm(form.dataset.confirm)) event.preventDefault()
}))
