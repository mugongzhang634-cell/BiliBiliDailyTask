using Refit;

namespace Ray.BiliBiliTool.Agent
{
    [Headers(
    "Accept:application/json, text/plain, */*",
    "Accept-Language:zh-CN,zh;q=0.9,en;q=0.8",
    "Referer:https://www.bilibili.com/",
    "Connection:keep-alive",
    "User-Agent:Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    )]
    public interface IBiliBiliApi
    {
    }
}