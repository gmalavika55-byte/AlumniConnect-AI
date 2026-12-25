import api from '../services/api';

export const COLD_START_TIMEOUT_MS = 60000;
export const COLD_START_MAX_ATTEMPTS = 3;
export const COLD_START_RETRY_DELAY_MS = 4000;

export const isTransientColdStartError = (error) => {
  if (!error) return false;
  if (error.name === 'CanceledError' || error.name === 'AbortError' || error.code === 'ERR_CANCELED') {
    return false;
  }

  const status = error.response?.status;
  if (status === 502 || status === 503 || status === 504) {
    return true;
  }

  // Never retry HTTP errors such as 400, 401, 403, 404, 429, or 500
  if (error.response) {
    return false;
  }

  if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT' || error.code === 'ERR_NETWORK') {
    return true;
  }

  const message = String(error.message || '').toLowerCase();
  return message.includes('timeout') || message.includes('network');
};

export const isRequestAborted = (error, signal) =>
  Boolean(
    signal?.aborted ||
      error?.name === 'CanceledError' ||
      error?.name === 'AbortError' ||
      error?.code === 'ERR_CANCELED'
  );

const waitWithAbort = (delayMs, signal) =>
  new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(new DOMException('Request aborted', 'AbortError'));
      return;
    }

    const timer = setTimeout(() => {
      if (signal) {
        signal.removeEventListener('abort', onAbort);
      }
      resolve();
    }, delayMs);

    const onAbort = () => {
      clearTimeout(timer);
      if (signal) {
        signal.removeEventListener('abort', onAbort);
      }
      reject(new DOMException('Request aborted', 'AbortError'));
    };

    if (signal) {
      signal.addEventListener('abort', onAbort, { once: true });
    }
  });

/**
 * Executes a read-only GET request with bounded cold-start retries (3 attempts, 4s delay, 60s timeout).
 * Retries only transient 502/503/504 responses and network timeouts; aborts cleanly on unmount.
 */
export const getWithColdStartRetry = async (url, options = {}) => {
  const {
    signal,
    isMountedRef,
    timeout = COLD_START_TIMEOUT_MS,
    maxAttempts = COLD_START_MAX_ATTEMPTS,
    retryDelayMs = COLD_START_RETRY_DELAY_MS,
    ...axiosConfig
  } = options;

  for (let attempt = 1; attempt <= maxAttempts; attempt += 1) {
    if (signal?.aborted || (isMountedRef && !isMountedRef.current)) {
      throw new DOMException('Request aborted', 'AbortError');
    }

    try {
      return await api.get(url, {
        ...axiosConfig,
        timeout,
        signal
      });
    } catch (error) {
      if (isRequestAborted(error, signal) || (isMountedRef && !isMountedRef.current)) {
        throw error;
      }

      if (attempt < maxAttempts && isTransientColdStartError(error)) {
        await waitWithAbort(retryDelayMs, signal);
        continue;
      }

      throw error;
    }
  }
};
