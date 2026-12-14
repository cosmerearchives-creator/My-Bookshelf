from playwright.sync_api import sync_playwright
from pathlib import Path
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path='/usr/bin/chromium',args=['--no-sandbox'])
 p=b.new_page(viewport={'width':360,'height':720})
 p.set_default_timeout(2500)
 p.on('pageerror',lambda e:print(e))
 p.route('https://openlibrary.org/**',lambda r:r.fulfill(json={'ISBN:9780306406157':{'title':'Physics','authors':[{'name':'Smith'}]}}))
 p.route('https://covers.openlibrary.org/**',lambda r:r.abort())
 p.route('https://appassets.androidplatform.net/assets/**',lambda r:r.fulfill(path='app/src/main/assets/'+r.request.url.split('/')[-1]))
 p.goto('https://appassets.androidplatform.net/assets/index.html')
 p.click('#wish');p.click('#add');p.evaluate("receiveISBN('0-306-40615-2')")
 p.wait_for_function("document.querySelector('#title').value==='Physics'")
 p.click('#save');p.reload();p.click('#wish');p.click('.volume')
 p.select_option('#collection','owned');p.click('#save')
 for term in ['physics','smith','0306406152','9780306406157','missing']:
  p.fill('#search',term)
  assert p.locator('.volume').count()==int(term!='missing')
 p.click('#add');p.evaluate("receiveISBN('9780306406157')")
 assert 'Already' in p.inner_text('#message')
 p.click('#remove');p.click('#remove')
 assert p.evaluate("localStorage['bookshelf.v1']")=='[]'
 print('passed')

 # Regression: the edit preview loaded, but the hidden shelf image never did.
 p.route('https://covers.openlibrary.org/b/isbn/9781501142970-M.jpg*',
         lambda r:r.fulfill(content_type='image/svg+xml',
             body='<svg xmlns="http://www.w3.org/2000/svg" width="140" height="210"><text y="60">It</text></svg>'))
 p.click('#add')
 p.fill('#isbn','9781501142970')
 p.click('#lookup')
 p.wait_for_selector('#preview:visible')
 p.fill('#title','It')
 p.fill('#author','Stephen King')
 p.click('#save')
 for step in ('save','reload','search'):
  if step=='reload': p.reload()
  if step=='search': p.fill('#search','King')
  p.wait_for_selector('.cover img:visible')
  assert p.locator('.cover img').evaluate('img => img.naturalWidth === 140')
 print('Cover regression passed')
