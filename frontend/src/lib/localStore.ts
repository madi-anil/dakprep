import { useSyncExternalStore } from 'react';

/**
 * Tiny browser-storage store. Until Google Sign-In exists (Phase 4B), a student's
 * profile and progress live ONLY on their own device. Nothing here is sent to the server.
 */
export interface LocalStore<T> {
  get(): T;
  set(next: T | ((prev: T) => T)): void;
  reset(): void;
  subscribe(listener: () => void): () => void;
}

export function createLocalStore<T>(
  key: string,
  fallback: T,
  sanitize: (raw: unknown) => T,
): LocalStore<T> {
  const listeners = new Set<() => void>();
  let cache: T | undefined;

  function read(): T {
    try {
      const raw = window.localStorage.getItem(key);
      return raw === null ? fallback : sanitize(JSON.parse(raw));
    } catch {
      return fallback;
    }
  }

  function notify() {
    listeners.forEach((listener) => listener());
  }

  function get(): T {
    if (cache === undefined) {
      cache = read();
    }
    return cache;
  }

  function set(next: T | ((prev: T) => T)) {
    const value = typeof next === 'function' ? (next as (prev: T) => T)(get()) : next;
    cache = value;
    try {
      window.localStorage.setItem(key, JSON.stringify(value));
    } catch {
      // Storage blocked or full: keep the value in memory for this session.
    }
    notify();
  }

  function reset() {
    cache = fallback;
    try {
      window.localStorage.removeItem(key);
    } catch {
      // ignore
    }
    notify();
  }

  if (typeof window !== 'undefined') {
    window.addEventListener('storage', (event) => {
      if (event.key === key) {
        cache = undefined;
        notify();
      }
    });
  }

  return {
    get,
    set,
    reset,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

export function useLocalStore<T>(store: LocalStore<T>): T {
  return useSyncExternalStore(store.subscribe, store.get);
}
