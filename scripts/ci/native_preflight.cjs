// Shared native candidate trust policy for preflight and connected APK.
const ENGINES = ["ps1","psp","dc","gc","ps2","hakux","xenia","armsx2","cemu","libretrodroid"];
const STANDALONE = '.github/workflows/cartdeck-standalone-debug.yml';
const PRODUCER = '.github/workflows/cartdeck-ci01-native-engine.yml';
const RECOVERY = '.github/workflows/cartdeck-emu-recovery.yml';
const JOB = 'Verify and retain one genuine native component';
const PRODUCT_PR = 417;
const PRODUCT_BASE = '4188ed5c59876e683b8291739507530f3af0b9e0';
const fullName = context => context.repo.owner + '/' + context.repo.repo;
const prefix = engine => 'native-ci01-' + engine + '-';
const suffix = (engine, artifact) => artifact.name.slice(prefix(engine).length);
const validName = (engine, artifact) => !artifact.expired &&
  artifact.name.startsWith(prefix(engine)) && /^[0-9a-f]{40}$/.test(suffix(engine, artifact));

async function trusted({github, context, engine, artifact, run, jobs}) {
  if (!validName(engine, artifact) || run.head_repository?.full_name !== fullName(context) ||
      String(artifact.workflow_run?.id) !== String(run.id) || run.status !== 'completed') return false;
  const sha = suffix(engine, artifact);
  if (run.path === PRODUCER && run.event === 'workflow_dispatch' &&
      run.conclusion === 'success' && sha === run.head_sha) {
    return (await jobs()).some(j => j.name === JOB && j.conclusion === 'success');
  }
  if (run.path === STANDALONE) {
    const names = ['Refresh native (' + engine + ') / ' + JOB];
    if (engine === 'ps2') names.push('Refresh Play! only / ' + JOB);
    if (engine === 'libretrodroid') names.push('Refresh LibretroDroid only / ' + JOB);
    if (!(await jobs()).some(j => names.includes(j.name) && j.conclusion === 'success')) return false;
    if (run.head_branch === 'master' && ['push','workflow_dispatch'].includes(run.event))
      return sha === run.head_sha;
    if (run.event !== 'pull_request') return false;
    // Actions records the PR head SHA, whereas checkout/receipt names use its merge SHA.
    // Verify the merge parents against the immutable run head and master ancestry.
    // The linked PR object's head/base metadata is mutable even on historical runs.
    // Bind to the immutable run head and the actual merge commit's parents instead.
    const currentPr = context.payload?.pull_request;
    // #417 is explicitly stacked on the owner-accepted immutable #415 checkpoint.
    // Permit a retained successful producer from that same PR and exact base only.
    const productBase = p => p.number === PRODUCT_PR && currentPr?.number === PRODUCT_PR &&
      p.base?.ref === 'engineering/pcomp-00a' && currentPr.base?.ref === p.base.ref &&
      p.base.sha === PRODUCT_BASE && currentPr.base.sha === PRODUCT_BASE &&
      p.head?.ref === 'engineering/gem-id-02-quick-setup' && p.head.ref === currentPr.head?.ref;
    const pr = (run.pull_requests || []).find(p =>
      p.head?.repo?.id === run.head_repository?.id && p.base?.repo?.id === run.head_repository?.id &&
      (p.base?.ref === 'master' || productBase(p)));
    if (!pr || !/^[0-9a-f]{40}$/.test(run.head_sha) ||
        !/^[0-9a-f]{40}$/.test(pr.base?.sha || '')) return false;
    try {
      const commit = (await github.rest.git.getCommit({...context.repo, commit_sha: sha})).data;
      if (commit.parents?.length !== 2 || commit.parents[1].sha !== run.head_sha) return false;
      const base = commit.parents[0].sha;
      if (pr.base.ref !== 'master') return base === PRODUCT_BASE;
      if (base === pr.base.sha) return true;
      // Master may also advance. Require ancestry of the merge's first parent
      // against the linked master base, not an arbitrary first parent.
      const comparison = (await github.rest.repos.compareCommitsWithBasehead({
        ...context.repo, basehead: base + '...' + pr.base.sha
      })).data;
      return ['ahead','identical'].includes(comparison.status) &&
        comparison.merge_base_commit?.sha === base;
    } catch (error) {
      if ([404,422].includes(error.status)) return false;
      throw error;
    }
  }
  // Retain the previously authorised recovery producer families, with exact receipt
  // verification still required for all contents. No new branch-specific exemptions.
  if (run.event !== 'pull_request') return false;
  const recovered = run.path === RECOVERY && ['hakux','xenia','armsx2','cemu','libretrodroid'].includes(engine) &&
    (run.head_branch?.startsWith('engineering/emu-recovery-') ||
      (engine === 'xenia' && run.head_branch === 'engineering/perf-stage02-xbox-20261121'));
  if (recovered) return run.conclusion === 'success' ||
    (engine === 'xenia' && (await jobs()).some(j => j.name === 'instrumented-xenia / ' + JOB && j.conclusion === 'success'));
  // Previously authorised immutable host producer (legacy compatibility only).
  return engine === 'libretrodroid' && run.path === STANDALONE &&
    String(run.id) === '44483195468' && run.head_sha === '54afc6f1efe9ddf0e6d10d0ff3e2fa35b71a25b2' &&
    run.conclusion === 'success' && run.head_branch === 'engineering/perf03-engine-config' &&
    artifact.name === 'native-ci01-libretrodroid-597df350d938ea60505da935384edbdd7ed8a983';
}

async function historical({github, context, engine, artifact}) {
  const id = artifact.workflow_run?.id;
  if (!id || String(id) === String(context.runId)) return false;
  const run = (await github.rest.actions.getWorkflowRun({...context.repo,run_id:id})).data;
  // Preserve the immutable legacy host exception before general standalone handling.
  if (engine === 'libretrodroid' && String(id) === '44483195468' &&
      run.head_repository?.full_name === fullName(context) && run.status === 'completed' &&
      run.event === 'pull_request' && run.path === STANDALONE &&
      run.head_sha === '54afc6f1efe9ddf0e6d10d0ff3e2fa35b71a25b2' &&
      run.conclusion === 'success' && run.head_branch === 'engineering/perf03-engine-config' &&
      artifact.name === 'native-ci01-libretrodroid-597df350d938ea60505da935384edbdd7ed8a983' &&
      validName(engine, artifact)) return true;
  return trusted({github,context,engine,artifact,run,
    jobs: () => github.paginate(github.rest.actions.listJobsForWorkflowRun,
      {...context.repo,run_id:id,per_page:100})});
}

async function listWithRateLimitRetry(list, warn, sleep = ms => new Promise(resolve => setTimeout(resolve, ms))) {
  try {
    return await list();
  } catch (error) {
    const headers = error.response?.headers;
    if (error.status !== 403 || headers?.['x-ratelimit-remaining'] !== '0') throw error;
    const delay = Number(headers['x-ratelimit-reset']) * 1000 - Date.now() + 5000;
    if (!Number.isFinite(delay) || delay < 0 || delay > 25 * 60_000) throw error;
    warn('Artifact API quota exhausted. Retrying the verified lookup after the installation quota resets.');
    await sleep(delay);
    return list();
  }
}

async function writeInventory({github,context,core}) {
  const fs = require('node:fs');
  const all = await listWithRateLimitRetry(
    () => github.paginate(github.rest.actions.listArtifactsForRepo,{...context.repo,per_page:100}),
    message => core.warning(message));
  const candidates = all.filter(artifact => ENGINES.some(engine => validName(engine,artifact)));
  fs.mkdirSync('work',{recursive:true});
  fs.writeFileSync('work/native-inventory.json', JSON.stringify(candidates)+'\n');
}

// Prefer an exact base artifact over a more recent rebuild in the continuous
// performance lane. All producer, provenance and current recipe checks still run.
function orderedCandidates(all, engine, pr) {
  const base = pr?.head?.ref === 'engineering/performance-continuous' ? pr.base?.sha : null;
  const rank = a => Number(base && suffix(engine, a) === base);
  return all.filter(a => validName(engine,a)).sort((a,b) =>
    rank(b) - rank(a) || new Date(b.created_at) - new Date(a.created_at));
}

async function preflight({github,context,core,engine}) {
  if (!ENGINES.includes(engine)) throw new Error('Unknown native component');
  const {spawnSync} = require('node:child_process');
  const fs = require('node:fs');
  const all = JSON.parse(fs.readFileSync('work/native-inventory.json','utf8'));
  const candidates = orderedCandidates(all,engine,context.payload?.pull_request);
  const directory = 'work/native-preflight/' + engine;
  const started = Date.now();
  let checked = 0, bytes = 0, selection = null;
  for (const artifact of candidates) {
    const trustedProducer = await listWithRateLimitRetry(
      () => historical({github,context,engine,artifact}),
      message => core.warning(message));
    if (!trustedProducer) continue;
    checked++;
    fs.rmSync(directory,{recursive:true,force:true});
    fs.mkdirSync(directory,{recursive:true});
    const downloaded = spawnSync('gh',['run','download',String(artifact.workflow_run.id),
      '--repo',fullName(context),'--name',artifact.name,'--dir',directory],{encoding:'utf8',stdio:['ignore','inherit','pipe']});
    if (downloaded.error) throw downloaded.error;
    if (downloaded.status !== 0) {
      const diagnostic = (downloaded.stderr || '').trim();
      if (/HTTP (404|410)\b|no valid artifacts found/i.test(diagnostic)) {
        core.warning('Native candidate expired or unavailable: '+artifact.id);
        continue;
      }
      const safeDiagnostic = diagnostic.replace(/https?:\/\/\S+/g, '[URL redacted]');
      throw new Error('Could not download native candidate '+artifact.id+': '+safeDiagnostic);
    }
    bytes += artifact.size_in_bytes || 0;
    const verified = spawnSync('python3',['scripts/ci/verify_native_preflight.py',engine,directory],{stdio:'inherit'});
    if (verified.error) throw verified.error;
    if (verified.status === 2) { core.info('Candidate rejected: '+artifact.id); continue; }
    if (verified.status !== 0) throw new Error('Native verifier failed unexpectedly: '+engine);
    selection = {run:String(artifact.workflow_run.id),name:artifact.name,id:String(artifact.id)};
    break;
  }
  fs.rmSync(directory,{recursive:true,force:true});
  fs.mkdirSync('work/native-selection',{recursive:true});
  const result = {engine,selection,checked,downloaded_bytes:bytes,elapsed_ms:Date.now()-started};
  fs.writeFileSync('work/native-selection/'+engine+'.json',JSON.stringify(result)+'\n');
  core.info(JSON.stringify(result));
}

async function selectForAssembly({github,context,core,engine,manifest}) {
  const selections = JSON.parse(manifest);
  if (Object.keys(selections).sort().join(',') !== [...ENGINES].sort().join(','))
    throw new Error('Incomplete native preflight selection');
  const current = (await github.rest.actions.getWorkflowRun({...context.repo,run_id:context.runId})).data;
  if (current.path !== STANDALONE || current.head_repository?.full_name !== fullName(context))
    throw new Error('Native selection requires the same-repository standalone pipeline');
  const jobs = await github.paginate(github.rest.actions.listJobsForWorkflowRun,
    {...context.repo,run_id:context.runId,per_page:100});
  if (!jobs.some(j => j.name === 'Preflight native ('+engine+')' && j.conclusion === 'success'))
    throw new Error('Native preflight did not pass: '+engine);
  const selected = selections[engine];
  let runId, artifact;
  if (selected === null) {
    if (!jobs.some(j => j.name === 'Refresh native ('+engine+') / '+JOB && j.conclusion === 'success'))
      throw new Error('Native refresh did not pass: '+engine);
    runId = context.runId;
    const all = await github.paginate(github.rest.actions.listWorkflowRunArtifacts,
      {...context.repo,run_id:runId,per_page:100});
    const matches = all.filter(a => !a.expired && a.name === prefix(engine)+context.sha);
    if (matches.length !== 1) throw new Error('Missing unique exact native refresh: '+engine);
    artifact = matches[0];
  } else {
    if (!selected || !/^\d+$/.test(selected.run) || !/^\d+$/.test(selected.id) ||
        !validName(engine,{name:selected.name,expired:false}))
      throw new Error('Invalid retained native selection: '+engine);
    runId = Number(selected.run);
    const all = await github.paginate(github.rest.actions.listWorkflowRunArtifacts,
      {...context.repo,run_id:runId,per_page:100});
    artifact = all.find(a => String(a.id) === selected.id && a.name === selected.name && !a.expired);
    if (!artifact || !await historical({github,context,engine,artifact}))
      throw new Error('Retained native selection lost provenance: '+engine);
  }
  core.setOutput(engine+'_run',String(runId));
  core.setOutput(engine+'_name',artifact.name);
}
module.exports = {orderedCandidates,ENGINES,trusted,historical,listWithRateLimitRetry,writeInventory,preflight,selectForAssembly};
