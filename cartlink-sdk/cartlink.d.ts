export type InteractiveCard =
  | {id:string;kind:"combo";steps:Array<{input:string;note?:string}>}
  | {id:string;kind:"checklist";entries:Array<{id:string;label:string}>}
  | {id:string;kind:"map";region:string;markers:Array<{id:string;label:string;x:number;y:number}>}
  | {id:string;kind:"progress";label:string;target:number;initial:number}
  | {id:string;kind:"calculator";operation:"add"|"subtract"|"multiply"|"divide"|"percent";left:string;right:string;unit?:string;initialLeft:number;initialRight:number}
  | {id:string;kind:"comparison";unit?:string;values:Array<{label:string;value:number}>};
export function validateInteractive(card:InteractiveCard):InteractiveCard;
export interface Category { id:string; label:string }
export interface SearchRequest { kind:string; query:string; offset:number; limit:12 }
export interface SearchResult { total:number; results:Array<{id:string;title:string}> }
export interface Card {interactive?:InteractiveCard;title:string;body?:string;subtitle?:string;attributes?:Array<{k:string;v:string}>;items?:string[];sequences?:Array<{name:string;input:string}>}
export interface ProviderOptions {id:string;kinds:Category[];search(request:SearchRequest):SearchResult|Promise<SearchResult>;open(record:{kind:string;id:string}):void|Promise<void>;onConnected?():void;initialQuery?:string;initialKind?:string}
export function buildReference(nonce:string,companionId:string,card:Card):object;
export function createProvider(options:ProviderOptions,env?:typeof globalThis):{readonly connected:boolean;pin(card:Card):boolean;close():void};
