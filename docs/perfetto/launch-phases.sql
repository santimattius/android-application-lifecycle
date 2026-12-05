-- Phases of every Activity Tracker launch span, in milliseconds from the startActivity call.
-- Record the trace with the app's atrace tags: -a <your.package> sched gfx view am wm
--
--   to_system_ms  call -> system_server startActivityInner (the intent reached the system)
--   to_pause_ms   call -> activityPause on the app main thread (the origin is paused)
--   to_bind_ms    call -> activityStart on the app main thread (ActivityThread launches the activity)
--   to_frame_ms   call -> first frame of the first real screen (the span's own duration)
--
-- Run it in the Query (SQL) page of ui.perfetto.dev or with trace_processor.
create or replace perfetto table _launch as
select s.id, s.ts, s.dur, s.name, p.upid, p.pid
from slice s
join process_track pt on s.track_id = pt.id
join process p using (upid)
where s.name like 'ActivityTracker.launch%';

create or replace perfetto table _main_slice as
select s.name, s.ts, s.dur, t.upid
from slice s
join thread_track tt on s.track_id = tt.id
join thread t using (utid)
where t.tid = (select pid from process where upid = t.upid);

select
  l.name as launch,
  round(l.dur / 1e6, 1) as to_frame_ms,
  round((select min(x.ts) from slice x where x.name = 'startActivityInner' and x.ts >= l.ts) / 1e6 - l.ts / 1e6, 1) as to_system_ms,
  round((select min(m.ts) from _main_slice m where m.upid = l.upid and m.name = 'activityPause' and m.ts >= l.ts) / 1e6 - l.ts / 1e6, 1) as to_pause_ms,
  round((select min(m.ts) from _main_slice m where m.upid = l.upid and m.name = 'activityStart' and m.ts >= l.ts) / 1e6 - l.ts / 1e6, 1) as to_bind_ms
from _launch l
order by l.ts;

-- State of the app main thread (the ActivityThread) from the call to the bind of the activity.
-- Running = executing, Runnable = ready but waiting for a CPU, S = sleeping (idle looper or
-- waiting), D = uninterruptible sleep (I/O). A large Runnable means CPU contention.
select
  l.name as launch,
  ts.state,
  round(sum(min(ts.ts + ts.dur, b.bind) - max(ts.ts, l.ts)) / 1e6, 1) as ms
from _launch l
join thread t on t.upid = l.upid and t.tid = l.pid
join thread_state ts on ts.utid = t.utid
join (
  select l2.id as lid,
         (select min(m.ts) from _main_slice m where m.upid = l2.upid and m.name = 'activityStart' and m.ts >= l2.ts) as bind
  from _launch l2
) b on b.lid = l.id
where ts.ts < b.bind and ts.ts + ts.dur > l.ts
group by l.id, ts.state
order by l.ts, ms desc;

-- Timeline of every launch: the events inside its span, in ms from the startActivity call. Read it
-- to split a chain through a trampoline: the first activityStart is the trampoline (see its
-- onCreate), the second startActivityInner is the trampoline starting the real screen, the second
-- activityPause is the trampoline pausing, and the next activityStart is the real screen binding.
select
  l.id as launch_id,
  l.name as launch,
  round((s.ts - l.ts) / 1e6, 1) as off_ms,
  round(s.dur / 1e6, 1) as dur_ms,
  s.name,
  coalesce(t.name, '-') as thread
from _launch l
join slice s on s.ts >= l.ts and s.ts <= l.ts + l.dur
left join thread_track tt on s.track_id = tt.id
left join thread t using (utid)
left join process p on t.upid = p.upid
where (s.name in ('startActivityInner', 'activityPause', 'activityStart', 'activityResume')
       or s.name like '%.onCreate' or s.name like 'ActivityTracker.firstFrame%')
  and (p.upid = l.upid or p.name = 'system_server' or p.upid is null)
order by l.id, s.ts;
