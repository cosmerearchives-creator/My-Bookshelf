'use strict';
const $ = id => document.getElementById(id);
const key = 'bookshelf.v1';
let books = JSON.parse(localStorage.getItem(key) || '[]');
let tab = 'owned', editing = -1, pending;
const clean = value => value.replace(/[\s-]/g,'').toUpperCase();

function canonical(value) {
  const code = clean(value);
  if (/^\d{9}[\dX]$/.test(code)) {
    const sum = [...code].reduce((s,d,i)=>s+(10-i)*(d==='X'?10:Number(d)),0);
    if (sum%11) return '';
    return withCheck('978'+code.slice(0,9));
  }
  return /^97[89]\d{10}$/.test(code) && withCheck(code.slice(0,12))===code ? code : '';
}
function withCheck(prefix) {
  const sum = [...prefix].reduce((s,d,i)=>s+Number(d)*(i%2?3:1),0);
  return prefix + ((10-sum%10)%10);
}
function cover(img,code) {
  img.hidden = true;
  img.onload = () => img.hidden = false;
  img.onerror = () => img.hidden = true;
  if (code) img.src = 'https://covers.openlibrary.org/b/isbn/'+code+'-M.jpg?default=false';
  else img.removeAttribute('src');
}
function render() {
  $('shelf').classList.toggle('bindings',spines);
  $('covers').setAttribute('aria-pressed',String(!spines));
  $('spines').setAttribute('aria-pressed',String(spines));
  for(const id of ['owned','wish']) {
    $(id).classList.toggle('active',tab===id);
    $(id).setAttribute('aria-pressed',String(tab===id));
  }
  const query = $('search').value.trim().toLowerCase();
  $('shelf').replaceChildren();
  let count = 0;
  books.forEach((b,index)=>{
    if (b.collection!==tab) return;
    if (!(b.title+' '+b.author).toLowerCase().includes(query) &&
        !(clean(query) && b.isbn.includes(canonical(query)||clean(query)))) return;
    count++;
    const item = document.createElement('button');
    item.className = 'volume';
    if (spines) drawSpine(item,b);
    else {
    item.innerHTML = '<span class="cover"><span></span><img alt=""></span><span class="wood"></span><strong></strong><small></small>';
    item.querySelector('.cover span').textContent = b.title;
    item.querySelector('strong').textContent = b.title;
    item.querySelector('small').textContent = b.author;
    cover(item.querySelector('img'),b.isbn);
    }
    item.onclick = ()=>openBook(index);
    $('shelf').append(item);
  });
  $('total').textContent = count+' book'+(count===1?'':'s');
  $('empty').hidden = !!count;
  $('intro').textContent = query?'No matching books':tab==='owned'?'Your first shelf awaits':'What’s on your reading list?';
  $('hint').textContent = query?'Try another title, author or ISBN.':tab==='owned'?'Scan a barcode or add a book by hand to see its cover here.':'Save books here and move them to your shelf when you get them.';
  $('quick').hidden = !!query;
}
function switchTab(id) {
  tab = id;
  $('search').value = '';
  render();
}
function openBook(index=-1) {
  editing = index;
  const b = books[index] || {collection:tab};
  resetPhoto(b.photo);
  for(const field of ['title','author','isbn','collection']) $(field).value = b[field] || '';
  $('heading').textContent = index<0?'Add a book':'Edit book';
  $('remove').hidden = index<0;
  $('remove').textContent = 'Remove book';
  $('message').textContent = '';
  cover($('preview'),b.isbn);
  $('editor').showModal();
}
function scan() {
  if (!navigator.userAgent.includes('wv')) {
    $('message').textContent = 'Scanning is available in the Android app. Enter an ISBN below.';
    return;
  }
  location.href = 'bookshelf://scan';
}
function receiveISBN(value) {
  if (!$('editor').open) openBook();
  $('isbn').value = value;
  lookup();
}
async function lookup() {
  pending?.abort();
  const code = canonical($('isbn').value);
  const status = $('message');
  if (!code) {
    status.textContent = 'Check the ISBN. Use the 10 or 13 digits on the book.';
    return;
  }
  const existing = books.findIndex(b=>b.isbn===code);
  if (existing>=0 && existing!==editing) {
    openBook(existing);
    status.textContent = 'Already saved. Change the collection below to move this book.';
    return;
  }
  cover($('preview'),code);
  status.textContent = 'Looking up this edition…';
  const request = pending = new AbortController();
  const timer = setTimeout(()=>request.abort(),10000);
  const before = [$('title').value,$('author').value];
  try {
    const response = await fetch('https://openlibrary.org/api/books?format=json&jscmd=data&bibkeys=ISBN:'+code,{signal:request.signal});
    if (!response.ok) throw Error();
    const info = (await response.json())['ISBN:'+code];
    if (request!==pending) return;
    if (!info?.title) {
      status.textContent = 'Edition not found. Add the details by hand.';
      return;
    }
    if ($('title').value===before[0]) $('title').value = info.title;
    if ($('author').value===before[1]) $('author').value = (info.authors||[]).map(a=>a.name).join(', ');
    status.textContent = 'Check the details before saving.';
  } catch {
    if (request===pending) status.textContent = 'Couldn’t reach Open Library. Retry or enter details below.';
  } finally {
    clearTimeout(timer);
  }
}
function cancelLookup() {
  pending?.abort();
  pending = null;
}
function persist(next,destination) {
  try {
    localStorage.setItem(key,JSON.stringify(next));
  } catch {
    $('message').textContent = 'Device storage unavailable. Changes were not saved.';
    return;
  }
  books = next;
  $('editor').close();
  switchTab(destination);
}
$('book').onsubmit = event=>{
  event.preventDefault();
  const b = {title:$('title').value.trim(),author:$('author').value.trim(),
    isbn:canonical($('isbn').value),collection:$('collection').value};
  if (!b.title || ($('isbn').value.trim() && !b.isbn)) {
    $('message').textContent = !b.title?'Enter a title.':'Check the ISBN or leave it blank.';
    return;
  }
  if (b.isbn && books.some((other,i)=>i!==editing && other.isbn===b.isbn)) {
    $('message').textContent = 'This edition is already saved. Tap Look up to edit it.';
    return;
  }
  if (photoData) b.photo = photoData;
  const next = books.slice();
  if (editing<0) next.unshift(b);
  else next[editing] = b;
  persist(next,b.collection);
};
$('remove').onclick = ()=>{
  if ($('remove').textContent==='Confirm removal') persist(books.filter((_,i)=>i!==editing),tab);
  else $('remove').textContent = 'Confirm removal';
};
$('isbn').oninput = ()=>{
  cancelLookup();
  $('message').textContent = '';
  cover($('preview'),'');
};
$('isbn').onkeydown = e=>{
  if (e.key==='Enter') { e.preventDefault(); lookup(); }
};
$('editor').onclose = cancelLookup;
$('close').onclick = ()=>$('editor').close();
$('quick').onclick = ()=>{openBook();scan()};
$('add').onclick = ()=>openBook();
$('lookup').onclick = lookup;
$('scan').onclick = scan;
$('owned').onclick = ()=>switchTab('owned');
$('wish').onclick = ()=>switchTab('wish');
$('search').oninput = render;

let spines = localStorage.getItem('shelfView')==='spines';
for (const view of ['covers','spines']) $(view).onclick = ()=>{
  spines = view==='spines';
  localStorage.setItem('shelfView',view);
  render();
};

const colors = new Map();
function dominant(img) {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 32;
  const ctx = canvas.getContext('2d');
  ctx.drawImage(img,0,0,32,32);
  const pixels = ctx.getImageData(0,0,32,32).data;
  const groups = new Map();
  for(let i=0;i<pixels.length;i+=4){
    if(pixels[i+3]<128) continue;
    const rgb = Array.from(pixels.slice(i,i+3));
    const bucket = rgb.map(n=>n>>6).join('');
    const group = groups.get(bucket)||{score:0,rgb};
    group.score += 1+(Math.max(...rgb)-Math.min(...rgb))/48;
    groups.set(bucket,group);
  }
  const best = [...groups.values()].sort((a,b)=>b.score-a.score)[0];
  return best && 'rgb('+best.rgb.map(n=>Math.round(n*0.47)+10).join(',')+')';
}
function drawSpine(item,b) {
  item.setAttribute('aria-label',[b.title,b.author].filter(Boolean).join(' — '));
  item.innerHTML = '<span class="binding"></span><span class="wood"></span>';
  const face = item.firstChild;
  if (b.photo) {
    const img = new Image();
    img.alt = '';
    img.src = b.photo;
    face.append(img);
    return;
  }
  face.innerHTML = '<span class="lettering"><b></b><i>◆</i><em></em></span>';
  face.querySelector('b').textContent = b.title;
  face.querySelector('em').textContent = b.author;
  const palette = ['#844532','#24544c','#514562','#71412f','#846021','#2c4966'];
  const hash = [...(b.isbn||b.title)].reduce((n,ch)=>(n*31+ch.codePointAt(0))>>>0,0);
  face.style.backgroundColor = palette[hash%palette.length];
  if (!b.isbn) return;
  if (!colors.has(b.isbn)) {
    colors.set(b.isbn,new Promise(resolve=>{
      const img = new Image();
      img.onload = ()=>{try {resolve(dominant(img))} catch {resolve(null)}};
      img.onerror = ()=>resolve(null);
      img.src = '/palette/'+b.isbn;
    }));
  }
  colors.get(b.isbn).then(color=>{
    if(color) face.style.backgroundColor = color;
    else colors.delete(b.isbn);
  });
}

let photoData, original, turns, generation = 0;
const strip = $('strip'), pen = strip.getContext('2d');
function resetPhoto(data) {
  generation++;
  original = null;
  photoData = data;
  $('save').disabled = false;
  $('photo').open = false;
  $('photoError').textContent = '';
  $('photoState').textContent = data?'· Saved':'· Generated';
  $('crop').hidden = !data;
  $('adjust').hidden = true;
  pen.clearRect(0,0,144,840);
  if(data) {
    const image = new Image(), id = generation;
    image.onload = ()=>{if(id===generation) pen.drawImage(image,0,0)};
    image.src = data;
  }
}
function cropPhoto() {
  if (!original) return;
  const w = original.width, h = original.height;
  const [width,height] = turns%2?[h,w]:[w,h];
  const scale = Math.max(144/width,840/height)*$('zoom').value/100;
  pen.save();
  pen.fillStyle = '#fff';
  pen.fillRect(0,0,144,840);
  pen.translate(width*scale/2+(144-width*scale)*$('pan').value/100,
                height*scale/2+(840-height*scale)*$('vertical').value/100);
  pen.rotate(turns*Math.PI/2);
  pen.scale(scale,scale);
  pen.drawImage(original,-w/2,-h/2);
  pen.restore();
  photoData = strip.toDataURL('image/jpeg',0.78);
}
$('camera').onclick = ()=>$('capture').click();
$('gallery').onclick = ()=>$('source').click();
$('clearPhoto').onclick = ()=>resetPhoto();
$('rotate').onclick = ()=>{turns=(turns+1)%4;cropPhoto()};
for(const slider of ['zoom','pan','vertical']) $(slider).oninput = cropPhoto;
for(const input of ['source','capture']) $(input).onchange = async e=>{
  const file = e.target.files[0];
  if(!file) return;
  e.target.value = '';
  const id = ++generation, url = URL.createObjectURL(file);
  $('save').disabled = true;
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    if(id!==generation) return;
    original = img;
    turns = img.width>img.height?1:0;
    $('pan').value = $('vertical').value = 50;
    $('zoom').value = 100;
    $('crop').hidden = $('adjust').hidden = false;
    $('photoError').textContent = '';
    $('photoState').textContent = '· Custom';
    cropPhoto();
    strip.scrollIntoView({block:'center'});
  } catch {
    if(id===generation) $('photoError').textContent = 'Could not open this photo. Try a JPEG or PNG.';
  } finally {
    URL.revokeObjectURL(url);
    if(id===generation) $('save').disabled = false;
  }
};
render();
$('export').onclick = ()=>{
  if(navigator.userAgent.includes('wv')) location.href='bookshelf://backup';
  else {
    const link = document.createElement('a');
    link.href = URL.createObjectURL(new Blob([JSON.stringify(books)],{type:'application/json'}));
    link.download = 'Bookshelf.json';
    link.click();
    setTimeout(()=>URL.revokeObjectURL(link.href),30000);
  }
};
$('import').onclick = ()=>$('restoreFile').click();
$('restoreFile').onchange = async event=>{
  const file = event.target.files[0];
  if(!file) return;
  event.target.value = '';
  const status = $('result');
  try {
    if(file.size>16*1024*1024) throw Error();
    const data = JSON.parse(await file.text());
    if(!Array.isArray(data)) throw Error();
    const next = data.map(({title,author,isbn,collection,photo})=>{
      if(typeof title!=='string'||!title.trim()||typeof author!=='string'||
         typeof isbn!=='string'||(isbn && canonical(isbn)!==isbn)||
         !['owned','wish'].includes(collection)||
         (photo!==undefined && (typeof photo!=='string'||!/^data:image\/jpeg;base64,[a-zA-Z0-9+/]+=*$/.test(photo)))) throw Error();
      return {title,author,isbn,collection,photo};
    });
    if(!confirm('Replace your current library of '+books.length+' with '+next.length+' books from this backup?')) return;
    localStorage.setItem(key,JSON.stringify(next));
    books = next;
    switchTab('owned');
    status.textContent = 'Library restored.';
  } catch {
    status.textContent = 'Restore failed. Check the backup file and available storage.';
  }
};
