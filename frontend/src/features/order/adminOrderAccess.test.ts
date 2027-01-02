import { afterEach, expect, it, vi } from 'vitest'
import { createElement, isValidElement } from 'react'
import { matchRoutes, Navigate, MemoryRouter } from 'react-router-dom'
import { renderToStaticMarkup } from 'react-dom/server'
import {canOpenOrderAdmin} from './adminOrderAccess'
afterEach(()=>{vi.unstubAllEnvs();vi.unstubAllGlobals();vi.resetModules()})
it.each([['',true],['auth,user',false],['order',true],['auth,user,order',true]])('keeps auth/order modes aligned for %s',(modules,expected)=>{
  vi.stubEnv('VITE_USE_MOCK','true');vi.stubEnv('VITE_REAL_MODULES',modules)
  expect(canOpenOrderAdmin()).toBe(expected)
})
it('opens real order admin for real auth/order and keeps unrelated mock admin blocked',async()=>{
  vi.stubEnv('VITE_USE_MOCK','true');vi.stubEnv('VITE_REAL_MODULES','auth,user,order');vi.resetModules()
  vi.stubGlobal('localStorage',{getItem:()=>null,setItem:()=>{},removeItem:()=>{}})
  const {routes}=await import('../../app/routes')
  const order=matchRoutes(routes,'/admin/orders')?.at(-1)?.route.element
  const inventory=matchRoutes(routes,'/admin/inventory')?.at(-1)?.route.element
  expect(isValidElement(order)&&order.type).not.toBe(Navigate)
  expect(renderToStaticMarkup(createElement(MemoryRouter,null,inventory))).toContain('Chức năng chưa khả dụng')
}, 15000)
