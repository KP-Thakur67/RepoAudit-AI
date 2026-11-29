import type {Finding} from './types';
export function validateRepoUrl(value:string){return /^https:\/\/github\.com\/[A-Za-z0-9][A-Za-z0-9-]{0,38}\/[A-Za-z0-9._-]+(?:\.git)?\/?$/.test(value.trim())}
export function scoreTone(score:number|null|undefined){if(score==null||!Number.isFinite(score))return {label:'N/A',tone:'neutral'};return {label:String(score),tone:score<50?'red':score<80?'amber':'green'} as const}
const rank:Record<string,number>={CRITICAL:0,HIGH:1,MEDIUM:2,LOW:3,INFO:4,INFORMATIONAL:4};
export interface FindingFilters {query?:string;severity?:string;category?:string;scanner?:string}
export function filterAndSortFindings(rows:Finding[],f:FindingFilters={}){const q=(f.query||'').trim().toLowerCase();return rows.filter(x=>{if(f.severity&&x.severity!==f.severity)return false;if(f.category&&x.category!==f.category)return false;if(f.scanner&&x.scanner!==f.scanner)return false;if(q&&!['title','message','ruleId','filePath','scanner','category','dependencyName'].some(k=>String((x as any)[k]??'').toLowerCase().includes(q)))return false;return true}).sort((a,b)=>(rank[a.severity||'']??5)-(rank[b.severity||'']??5))}
export const categories=[['SECURITY','Security'],['DEPENDENCIES','Dependencies'],['CODE_QUALITY','Code Quality'],['DOCUMENTATION','Documentation']] as const;
export function safeCount(value:unknown){const n=Number(value);return Number.isFinite(n)?n:0}
