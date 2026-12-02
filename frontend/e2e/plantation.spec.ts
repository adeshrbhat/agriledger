import { readFile } from 'node:fs/promises'
import { expect, test } from '@playwright/test'

test('owner records plantation income and stock and downloads statement formats',async({page})=>{
  const password=process.env.OWNER_PASSWORD
  expect(password).toBeTruthy()
  await page.goto('/')
  await page.getByLabel('Username').fill('owner')
  await page.getByLabel('Password',{exact:true}).fill(password!)
  await page.getByRole('button',{name:'Sign in'}).click()
  await expect(page.getByRole('heading',{name:'Farm overview'})).toBeVisible()
  const nav=page.getByRole('navigation')
  const code=Date.now().toString()
  const name='Export estate '+code
  const store='Store '+code
  const item='Fertilizer '+code

  await nav.getByRole('link',{name:'Plantation operations'}).click()
  const plantation=page.locator('section').filter({has:page.getByRole('heading',{name:'Register plantation',exact:true})})
  await plantation.getByLabel('Plantation name').fill(name)
  await plantation.getByLabel('Land area').fill('2.5')
  await plantation.getByRole('combobox',{name:'Unit',exact:true}).selectOption('ACRE')
  await plantation.getByRole('button',{name:'Save',exact:true}).click()
  await expect(page.getByRole('cell',{name,exact:true})).toBeVisible()

  await nav.getByRole('link',{name:'Stock and warehouses'}).click()
  await page.getByRole('button',{name:'Warehouses',exact:true}).click()
  const addWarehouse=page.locator('section').filter({has:page.getByRole('heading',{name:'Add warehouse',exact:true})})
  await addWarehouse.getByLabel('Warehouse name').fill(store)
  await addWarehouse.getByRole('combobox',{name:'Plantation',exact:true}).selectOption({label:name})
  await addWarehouse.getByRole('button',{name:'Save',exact:true}).click()
  await expect(page.getByRole('cell',{name:store,exact:true})).toBeVisible()

  await page.getByRole('button',{name:'Items',exact:true}).click()
  const addItem=page.locator('section').filter({has:page.getByRole('heading',{name:'Register an inventory item',exact:true})})
  await addItem.getByLabel('Item name').fill(item)
  await addItem.getByLabel('Item code').fill(code)
  await addItem.getByLabel('Category').fill('Fertilizer')
  await addItem.getByRole('combobox',{name:'Type',exact:true}).selectOption('INPUT')
  await addItem.getByLabel('Base unit').fill('kg')
  await addItem.getByRole('button',{name:'Save',exact:true}).click()
  await expect(page.getByRole('cell',{name:item,exact:true})).toBeVisible()

  await page.getByRole('button',{name:'Stock entry',exact:true}).click()
  await page.getByRole('combobox',{name:'Item',exact:true}).selectOption({label:item})
  await page.getByRole('combobox',{name:'Warehouse',exact:true}).selectOption({label:store})
  await page.getByLabel('Quantity',{exact:true}).fill('10')
  await page.getByLabel('Total cost').fill('150')
  await page.getByRole('combobox',{name:'Cash or bank account',exact:true}).selectOption({label:'Farm cash'})
  await page.getByRole('combobox',{name:'Plantation',exact:true}).selectOption({label:name})
  await page.getByRole('button',{name:'Save stock movement'}).click()
  await expect(page.getByText(/Recorded stock operation #/)).toBeVisible()

  await nav.getByRole('link',{name:'Farm finances'}).click()
  await page.getByRole('button',{name:'Entry',exact:true}).click()
  await page.getByRole('combobox',{name:'Transaction type',exact:true}).selectOption('INCOME')
  await page.getByLabel('Amount',{exact:true}).fill('800')
  await page.getByRole('combobox',{name:'Cash or bank account',exact:true}).selectOption({label:'Farm cash'})
  await page.getByRole('combobox',{name:'Category',exact:true}).selectOption({label:'Other operating income'})
  await page.getByRole('combobox',{name:'Plantation',exact:true}).selectOption({label:name})
  await page.getByLabel('Description').fill('Fixture income '+code)
  await page.getByRole('button',{name:'Post transaction'}).click()
  await expect(page.getByText(/Posted journal #/)).toBeVisible()

  await nav.getByRole('link',{name:'Statements & Downloads'}).click()
  await page.getByRole('combobox',{name:'Date range',exact:true}).selectOption('Today')
  await page.getByLabel('Stock and movements',{exact:true}).check()
  await page.getByText('Advanced filters',{exact:true}).click()
  await page.getByRole('combobox',{name:'Plantation',exact:true}).selectOption({label:name})
  await page.getByRole('button',{name:'Preview statement'}).click()
  await expect(page.getByRole('heading',{name:'Statement preview'})).toBeVisible()
  await expect(page.getByRole('cell',{name:'Fixture income '+code,exact:true}).first()).toBeVisible()
  await expect(page.getByRole('cell',{name:item+' (kg)',exact:true}).first()).toBeVisible()
  for(const format of ['PDF','XLSX','DOCX','CSV','HTML','ZIP']){
    await page.getByRole('combobox',{name:'Export format',exact:true}).selectOption(format)
    const [file]=await Promise.all([page.waitForEvent('download'),page.getByRole('button',{name:'Download statement'}).click()])
    expect(file.suggestedFilename()).toMatch(new RegExp('\\.'+format.toLowerCase()+'$'))
    const bytes=await readFile(await file.path())
    if(format==='PDF')expect(bytes.subarray(0,5).toString()).toBe('%PDF-')
    if(['XLSX','DOCX','ZIP'].includes(format))expect(bytes.subarray(0,2).toString()).toBe('PK')
    if(['HTML','CSV'].includes(format))expect(bytes.toString()).toContain('Fixture income '+code)
  }
})
