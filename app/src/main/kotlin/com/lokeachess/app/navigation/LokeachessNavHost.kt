package com.lokeachess.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.lokeachess.app.AppContainer
import com.lokeachess.app.ui.FoundationRoute
import com.lokeachess.app.ui.FoundationViewModel
import com.lokeachess.core.navigation.LokeachessDestination

@Composable
fun LokeachessNavHost(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = LokeachessDestination.Foundation,
        modifier = modifier,
    ) {
        composable<LokeachessDestination.Foundation> {
            val viewModel: FoundationViewModel = viewModel(
                factory = FoundationViewModel.factory(appContainer.chessCoreGateway),
            )
            FoundationRoute(viewModel = viewModel)
        }
    }
}
