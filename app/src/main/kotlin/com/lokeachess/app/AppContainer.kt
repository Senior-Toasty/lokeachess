package com.lokeachess.app

import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.createChessCoreGateway

/**
 * Manual dependency container for application-scoped services.
 */
class AppContainer(
    val chessCoreGateway: ChessCoreGateway = createChessCoreGateway(),
)
