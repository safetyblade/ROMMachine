export type InteractiveCard =
  | {id:string;kind:"panel";tools:PublicInstrument[]}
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

/** Optional local companion descriptor. Never authorizes new bridge messages. */
export type NativeToolV1 =
  | "stopwatch" | "countdown" | "split" | "lap" | "sector" | "counter" | "score"
  | "checklist" | "map" | "marker" | "notes" | "session" | "segment" | "checkpoint"
  | "splits" | "pb" | "delta" | "instructions" | "practice" | "summary";
export interface ToolManifestV1 {
  schemaVersion:1;
  provider:string;
  transport:"cartlink/2";
  routeKey:string;
  reference:string;
  capabilities:NativeToolV1[];
}
export interface MapSheetV1 {
  mapId:string;
  regionId:string;
  areaId:string;
  floorId:string;
}
export interface PointV1 extends MapSheetV1 {
  id:string;
  name:string;
  category:string;
  x:number;
  y:number;
  status:"unvisited"|"visited"|"completed"|"attention";
  custom:boolean;
}
export interface ViewportV1 extends MapSheetV1 {
  schemaVersion:1;
  centerX:number;
  centerY:number;
  zoom:number;
  layers:string[];
  markers:PointV1[];
  selectedId?:string;
}
export interface SessionV1<Run,Game,Category,Route> {
  format:"cartlink.session";
  version:1;
  personalBests?:Run[];
  data:{
    games:[Game];
    categories:[Category];
    routes:[Route];
    runs:Run[];
    attempts:Array<Run & {kind:"practice"|"abandoned";routeId:string;segment:number;target?:number}>;
  };
}

/** Explicit per-game document. Never passed on the reference message port. */
export interface ArcadeSessionV1 {
  format: "arcade.session";
  version: 1;
  game: { id: string; title: string; guide: object; platforms: string[] };
  config: Record<string, unknown>;
  scores: ArcadeScoreV1[];
  personalBests: ArcadeScoreV1[];
  practice: ArcadeRowV1[];
  matches: ArcadeRowV1[];
  challenges: ArcadeRowV1[];
  achievements: ArcadeRowV1[];
}
export interface ArcadeRowV1 { id: string; gameId: string; [key: string]: unknown }
export interface ArcadeScoreV1 extends ArcadeRowV1 {
  player: string;
  score: number;
  date: string;
  platform?: string | null;
  edition?: string | null;
  rules?: string | null;
}

export interface InstrumentBase {
 id:string; label:string; revision?:number; scope?:"cartridge"; collapsed?:boolean; reset?:"initial"|"confirm";
 shortLabel?:string; icon?:"time"|"health"|"score"|"goal"; group?:"A"|"B"|"C";
 compact?:"read"|"actions"; presentation?:"micro"|"mini"|"expanded";
}
type RangeConfig = {initial:number; min:number; max:number; step:number; down?:number; unit?:string; target?:number};
export type PublicInstrument = InstrumentBase & (
 | {type:"stopwatch"|"lap"}
 | {type:"notes";starter?:string}
 | {type:"countdown";presets:number[]}
 | {type:"split"|"sector"|"checklist";points:string[]}
 | ({type:"health"|"resource"|"counter"} & RangeConfig)
 | ({type:"score";players:string[]} & RangeConfig)
 | {type:"turn"; players:string[]}
 | {type:"dice";sides:number;count:number;modifier:number}
 | {type:"status";turns:number;targetName:string}
 | {type:"calculator";operation:"add"|"subtract"|"multiply"|"divide"|"percent";unit?:string}
);
export type PublicType = PublicInstrument["type"];
export const instrumentNames:PublicType[];
export const instrumentFields:Record<PublicType,object>;
export function validateTool(value:unknown):PublicInstrument;
export function newInstrument(type:PublicType,id?:string,label?:string):PublicInstrument;
export interface DataPlugin {
 schemaVersion:1;type:"data";id:string;name:string;games:string[];version:string;license:string;
 instruments?:PublicType[];description?:string;
 release?:{provider:string;sourceRevision:string;exportedAt:string;minimumContract:"CL-OPEN-01"};
 records:Array<{id:string;gameId?:string;editionId?:string;category:string;title:string;body:string;attributes?:Array<{k:string;v:string}>;interactive?:InteractiveCard}>;
}

/** Requested instrument names do not grant any permissions. */
export interface WebPlugin {
 schemaVersion:1;type:"web";id:string;name:string;version:string;entryUrl:string;
 games:string[];capabilities:("search"|"pin"|"reference"|"commands")[];
 instruments?:PublicType[];license:string;
}
