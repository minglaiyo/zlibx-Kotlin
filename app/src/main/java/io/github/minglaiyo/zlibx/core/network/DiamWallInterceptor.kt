package io.github.minglaiyo.zlibx.core.network

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * DiamWall 挑战拦截器插槽（阶段 1：直通，不做任何事）。
 *
 * Flutter 版在 Dio 层挂了 `DiamWallInterceptor`；原生版对应到这里。
 * 挑战求解是后续阶段的事：到时在此检测挑战响应（503 + 挑战页特征，
 * 对应 `AppError.Auth(CHALLENGE_REQUIRED)`），并用 WebView 解题后重放请求。
 * 阶段 1 只把拦截器留在链里，保证后续阶段不用改 [NetworkModule] 的装配。
 */
class DiamWallInterceptor @Inject constructor() : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        // TODO(阶段 2+/4)：检测 DiamWall 挑战并求解；当前直通。
        return chain.proceed(chain.request())
    }
}
