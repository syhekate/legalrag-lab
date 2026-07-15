import { mockFixtures } from './fixtures'
import type { SearchResponse } from './types'
export class SearchApiError extends Error { constructor(message:string,public readonly kind:'network'|'client'|'server'){super(message)} }
const isMockMode=()=>import.meta.env.VITE_MOCK==='1'||new URLSearchParams(window.location.search).get('mock')==='1'
export async function searchLaws(query:string,topK=5):Promise<SearchResponse>{
if(isMockMode()){await new Promise(resolve=>window.setTimeout(resolve,350));const fixture=mockFixtures[query];if(!fixture)return {query,results:[]};return {query,...fixture,results:fixture.results.slice(0,topK)}}
let response:Response
try{response=await fetch('/api/search',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({query,topK})})}
catch{throw new SearchApiError('서버에 연결할 수 없습니다. 네트워크 상태를 확인해 주세요.','network')}
if(!response.ok){if(response.status<500)throw new SearchApiError('검색어를 확인한 뒤 다시 시도해 주세요.','client');throw new SearchApiError('서버에서 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.','server')}
return response.json() as Promise<SearchResponse>
}
