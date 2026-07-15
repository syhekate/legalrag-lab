export interface SearchResult { lawName:string; articleNo:string; articleTitle:string; snippet:string; sourceUrl:string; score:number }
export interface SearchResponse { query:string; results:SearchResult[]; answerable?:boolean|null; [key:string]:unknown }
