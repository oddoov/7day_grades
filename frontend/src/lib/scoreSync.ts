import { useEffect, useRef, useState } from "react";
import { apiFetch } from "./api";

function taskRequest<T>(path: string, token: string, body?: unknown) {
  return apiFetch<T>(path, { token, signal: AbortSignal.timeout(15000),
    ...(body === undefined ? {} : { method: "POST", body: JSON.stringify(body) }) });
}

export type ScoreSyncResult = {
  configured: boolean;
  message: string;
  classCode: string;
  requestedExamCount: number;
  syncedExamCount: number;
  upsertedScoreCount: number;
  examNames: string[];
  includeUnpublished?: boolean;
  includeQuestionScores?: boolean;
  questionScoreSubjects?: string[];
  discoveredExamCount?: number;
  rawLog?: string;
};

export type ScoreSyncTask = {
  id: number;
  status: string;
  message: string;
  result?: ScoreSyncResult | null;
};

export function useScoreSync(token: string | null, enabled: boolean) {
  const [task, setTask] = useState<ScoreSyncTask | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [connectionError, setConnectionError] = useState("");
  const generation = useRef(0);
  const submittingRef = useRef(false);

  useEffect(() => {
    const version = ++generation.current;
    setTask(null);
    setConnectionError("");
    setSubmitting(false);
    submittingRef.current = false;
    if (token && enabled) {
      taskRequest<ScoreSyncTask | null>("/settings/seven-day-sync-tasks/current", token)
        .then(current => { if (generation.current === version) setTask(current); })
        .catch(() => {});
    }
    return () => { generation.current++; };
  }, [token, enabled]);

  useEffect(() => {
    if (!token || !enabled || task?.status !== "RUNNING") return;
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout>;
    const poll = async () => {
      try {
        const current = await taskRequest<ScoreSyncTask>(`/settings/seven-day-sync-tasks/${task.id}`, token);
        if (!cancelled) { setTask(current); setConnectionError(""); }
        if (current.status !== "RUNNING") return;
      } catch {
        if (!cancelled) setConnectionError("进度连接暂时中断，正在重连；同步任务仍在后台运行。");
      }
      if (!cancelled) timer = setTimeout(poll, 2000);
    };
    timer = setTimeout(poll, 1000);
    return () => { cancelled = true; clearTimeout(timer); };
  }, [token, enabled, task?.id, task?.status]);

  async function start(request: unknown) {
    if (!token || !enabled || submittingRef.current || task?.status === "RUNNING") return;
    const version = ++generation.current;
    submittingRef.current = true;
    setSubmitting(true);
    setTask(null);
    setConnectionError("");
    try {
      let current: ScoreSyncTask;
      try {
        current = await taskRequest<ScoreSyncTask>("/settings/seven-day-sync-tasks", token, request);
      } catch (error) {
        // A lost submission response must not trigger a second sync.
        const recovered = await taskRequest<ScoreSyncTask | null>("/settings/seven-day-sync-tasks/current", token).catch(() => null);
        if (recovered?.status !== "RUNNING") throw error;
        current = recovered;
      }
      if (generation.current === version) setTask(current);
    } finally {
      if (generation.current === version) { submittingRef.current = false; setSubmitting(false); }
    }
  }

  return { task, start, busy: submitting || task?.status === "RUNNING", connectionError };
}
