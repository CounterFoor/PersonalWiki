/**
 * Shared error type that the HTTP layer knows how to turn into a JSON error
 * response: { error: { code, message } }.
 */
export class HttpError extends Error {
  /**
   * @param {number} status HTTP status code
   * @param {string} code machine readable error code from protocol section 5
   * @param {string} message human readable message
   * @param {Record<string, string>} [headers] extra response headers
   */
  constructor(status, code, message, headers) {
    super(message);
    this.name = 'HttpError';
    this.status = status;
    this.code = code;
    this.headers = headers;
  }
}
