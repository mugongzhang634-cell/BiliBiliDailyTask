using Refit;

namespace Ray.BiliBiliTool.Agent
{
    [Headers(
    "Accept:application/json, text/plain, */*",
    "Accept-Language:zh-CN,zh;q=0.9,en;q=0.8",
    "Origin:https://www.bilibili.com",
    "Referer:https://www.bilibili.com/",
    "Sec-Fetch-Site:same-site",
    "Sec-Fetch-Mode:cors",
    "Sec-Fetch-Dest:empty",
    "sec-ch-ua:\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"",
    "sec-ch-ua-mobile:?0",
    "sec-ch-ua-platform:\"Linux\"",
    "Connection:keep-alive",
    "User-Agent:Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    )]
    public interface IBiliBiliApi
    {
    }
}