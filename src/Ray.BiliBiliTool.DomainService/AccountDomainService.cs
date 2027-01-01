using System;
using System.Text.Json;
using Microsoft.Extensions.Logging;
using Refit;
using Ray.BiliBiliTool.Agent.Dtos;
using Ray.BiliBiliTool.Agent.Interfaces;
using Ray.BiliBiliTool.DomainService.Attributes;
using Ray.BiliBiliTool.DomainService.Interfaces;

namespace Ray.BiliBiliTool.DomainService
{
    /// <summary>
    /// 账户
    /// </summary>
    public class AccountDomainService : IAccountDomainService
    {
        private readonly ILogger<AccountDomainService> _logger;
        private readonly IDailyTaskApi _dailyTaskApi;

        public AccountDomainService(ILogger<AccountDomainService> logger,
            IDailyTaskApi dailyTaskApi)
        {
            _logger = logger;
            _dailyTaskApi = dailyTaskApi;
        }

        /// <summary>
        /// 登录
        /// </summary>
        /// <returns></returns>
        [LogIntercepter("登录")]
        public UseInfo LoginByCookie()
        {
            BiliApiResponse<UseInfo> apiResponse;
            try
            {
                apiResponse = _dailyTaskApi.LoginByCookie().GetAwaiter().GetResult();
            }
            catch (ApiException ex)
            {
                string body = ex.Content ?? "(empty response body)";
                if (body.Length > 1200)
                {
                    body = body.Substring(0, 1200) + "...(truncated)";
                }

                _logger.LogError("Bilibili login HTTP request failed. HTTP status: {status}; response: {body}",
                    (int)ex.StatusCode, body);
                throw;
            }

            if (apiResponse == null)
            {
                throw new InvalidOperationException("Bilibili login API returned an empty response. This is a network/API response problem, not proof that the Cookie is invalid.");
            }

            if (apiResponse.Code != 0)
            {
                _logger.LogError("Bilibili login API rejected the request. API code: {code}; message: {message}. Check the API risk-control/network response before replacing the Cookie.",
                    apiResponse.Code, apiResponse.Message ?? "(no message)");
                throw new InvalidOperationException("Bilibili login API rejected the request. API code: " + apiResponse.Code + "; message: " + (apiResponse.Message ?? "(no message)"));
            }

            if (apiResponse.Data == null)
            {
                throw new InvalidOperationException("Bilibili login API returned code 0 but no account data. The response format or API behavior may have changed.");
            }

            if (!apiResponse.Data.IsLogin)
            {
                _logger.LogError("Bilibili nav API responded normally but isLogin=false. The request reached Bilibili, but the supplied session was not accepted. Check Cookie field mapping/encoding and session validity; this result alone does not identify which one is wrong.");
                throw new InvalidOperationException("Bilibili did not accept the session Cookie (isLogin=false).");
            }

            _logger.LogInformation("登录成功");

            UseInfo useInfo = apiResponse.Data;

            //用户名模糊处理
            _logger.LogInformation("用户名称: {0}", useInfo.GetFuzzyUname());
            _logger.LogInformation("硬币余额: {0}", useInfo.Money);

            if (useInfo.Level_info != null && useInfo.Level_info.Current_level < 6)
            {
                _logger.LogInformation("距离升级到Lv{0}还有: {1}天",
                    useInfo.Level_info.Current_level + 1,
                    (useInfo.Level_info.Next_exp - useInfo.Level_info.Current_exp) / 65);
            }
            else if (useInfo.Level_info != null)
            {
                _logger.LogInformation("当前等级Lv6，经验值为：{0}", useInfo.Level_info.Current_exp);
            }

            return useInfo;
        }

        /// <summary>
        /// 获取每日任务完成情况
        /// </summary>
        /// <returns></returns>
        //[LogIntercepter("获取今日任务完成状态")]
        public DailyTaskInfo GetDailyTaskStatus()
        {
            var result = new DailyTaskInfo();
            var apiResponse = _dailyTaskApi.GetDailyTaskRewardInfo().Result;
            if (apiResponse.Code == 0)
            {
                //_logger.LogInformation("请求本日任务完成状态成功");
                result = apiResponse.Data;
            }
            else
            {
                _logger.LogWarning("获取今日任务完成状态失败：{result}", JsonSerializer.Serialize(apiResponse));
                result = _dailyTaskApi.GetDailyTaskRewardInfo().Result.Data;
                //todo:偶发性请求失败，再请求一次，这么写很丑陋，待用polly再框架层面实现
            }

            return result;
        }
    }
}
