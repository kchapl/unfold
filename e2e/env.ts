/**
 * The suite targets any server that implements the API and test harness.
 * Set E2E_BASE_URL to point at Flask, the Scala server, or a remote host.
 */
export const BASE_URL = (process.env.E2E_BASE_URL ?? 'http://127.0.0.1:5055').replace(/\/$/, '');
