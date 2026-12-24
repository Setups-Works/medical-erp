/*
 * Runs in <head> before anything else.
 *
 * 1. Marks that scripts work, so headings are only hidden when something is there to reveal them.
 * 2. Works around a Next 15 static-export bug: links fetch `<page>/index.txt`, and when that request fails (a dropped
 *    connection) the router opens the .txt file itself. A failed request is turned into an error response for the same
 *    address, which the router handles properly by loading the real page.
 */
export const headScript = `
document.documentElement.classList.add("js");
(function () {
  var real = window.fetch;
  window.fetch = function (input, init) {
    return real.apply(this, arguments).catch(function (error) {
      var url = String(input && input.url ? input.url : input);
      var aborted = (init && init.signal && init.signal.aborted) || (error && error.name === "AbortError");
      if (aborted || !/\\.txt(\\?|$)/.test(url)) throw error;
      var response = new Response(null, { status: 503 });
      Object.defineProperty(response, "url", { value: new URL(url, location.href).href });
      return response;
    });
  };
})();`;
