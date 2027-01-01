using System;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Extensions.Logging;

namespace Ray.BiliBiliTool.Agent
{
    /// <summary>
    /// HttpClient diagnostics for Bilibili API responses.
    /// </summary>
    public class MyHttpClientDelegatingHandler : DelegatingHandler
    {
        private readonly ILogger<MyHttpClientDelegatingHandler> _logger;

        public MyHttpClientDelegatingHandler(ILogger<MyHttpClientDelegatingHandler> logger)
        {
            _logger = logger;
        }

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            _logger.LogDebug("[{method}] {url}", request.Method, request.RequestUri);

            HttpResponseMessage response = await base.SendAsync(request, cancellationToken);

            string contentType = response.Content?.Headers?.ContentType?.ToString() ?? "(none)";
            _logger.LogInformation("Bilibili API response: {method} {url} -> HTTP {status}; Content-Type={contentType}",
                request.Method, request.RequestUri, (int)response.StatusCode, contentType);

            if (!response.IsSuccessStatusCode && response.Content != null)
            {
                string body = await response.Content.ReadAsStringAsync();
                if (body.Length > 2000)
                {
                    body = body.Substring(0, 2000) + "...(truncated)";
                }

                _logger.LogWarning("Bilibili API error response body (max 2000 chars): {body}", body);
            }

            return response;
        }
    }
}