import pg from 'pg'
import { guardDatabaseUrl } from './config.mjs'
pg.types.setTypeParser(20,value=>{const number=Number(value);if(!Number.isSafeInteger(number))throw new Error('Số trong lab vượt miền an toàn.');return number})
export class LabDatabase {
  constructor(config) {
    this.config=config;this.connection={...guardDatabaseUrl(config.dbUrl),user:config.dbUser,password:config.dbPassword}
    this.pool=new pg.Pool({...this.connection,max:5,connectionTimeoutMillis:5000})
  }
  async initialize() {
    const admin=new pg.Client({...this.connection,database:'postgres'});await admin.connect()
    try {const exists=await admin.query('SELECT 1 FROM pg_database WHERE datname=$1',['laptop_store_checkout_lab']);if(!exists.rowCount)await admin.query('CREATE DATABASE laptop_store_checkout_lab')}
    finally {await admin.end()}
    const client=await this.pool.connect()
    try {
      const marker=await client.query("SELECT to_regclass('checkout_lab.marker') AS name")
      if(!marker.rows[0].name) {
        const tables=await client.query("SELECT count(*) AS count FROM information_schema.tables WHERE table_schema='public'")
        if(tables.rows[0].count!==0)throw new Error('DB đã có dữ liệu nhưng thiếu marker lab. Không tiếp tục.')
        await client.query('BEGIN');await client.query('CREATE SCHEMA checkout_lab');await client.query('CREATE TABLE checkout_lab.marker (id text PRIMARY KEY, created_at timestamptz NOT NULL DEFAULT now())');await client.query('INSERT INTO checkout_lab.marker(id) VALUES ($1)',[this.config.marker]);await client.query('COMMIT')
      }
      await this.assertMarker(client)
    }catch(error){await client.query('ROLLBACK').catch(()=>{});throw error}finally{client.release()}
  }
  async assertMarker(client=this.pool) {
    const db=await client.query('SELECT current_database() AS name')
    if(db.rows[0].name!=='laptop_store_checkout_lab')throw new Error('Sai DB. Không ghi dữ liệu.')
    const marker=await client.query('SELECT id FROM checkout_lab.marker')
    if(marker.rowCount!==1||marker.rows[0].id!==this.config.marker)throw new Error('Marker lab không khớp. Không ghi dữ liệu.')
  }
  async transaction(work) {
    const client=await this.pool.connect()
    try {await client.query('BEGIN');await this.assertMarker(client);const value=await work(client);await client.query('COMMIT');return value}
    catch(error){await client.query('ROLLBACK').catch(()=>{});throw error}finally{client.release()}
  }
  async query(text,args=[]) {await this.assertMarker();return this.pool.query(text,args)}
  async close(){await this.pool.end()}
}
