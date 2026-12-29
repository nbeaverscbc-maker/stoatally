package com.tribixbite.stoatally.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.composables.generic.ListHeader
import com.tribixbite.stoatally.settings.providers.GiphyKeyStorageProvider
import kotlinx.coroutines.launch

/**
 * Settings -> APIs: bring-your-own API keys for third-party services.
 *
 * Currently hosts the Giphy key used by the GIF picker's Giphy tab
 * (see GifPickerSheet). Device-local storage only; blank removes the key
 * and hides the tab again. gifbox is never affected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApisSettingsScreen(
    navController: NavController,
    viewModel: ApisSettingsScreenViewModel = viewModel()
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        text = "APIs",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        navController.popBackStack()
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.icn_arrow_back_24dp),
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
            )
        },
    ) { pv ->
        val scrollState = rememberScrollState()
        Column(
            Modifier
                .padding(pv)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            ListHeader {
                Text(text = "Giphy")
            }

            Text(
                "Paste your Giphy Android SDK key to enable the Giphy tab in the " +
                    "GIF picker. Free keys at developers.giphy.com. Stored on this " +
                    "device only.",
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 16.dp),
            )

            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                OutlinedTextField(
                    value = viewModel.giphyKey,
                    onValueChange = { viewModel.updateGiphyKey(it) },
                    label = { Text("Giphy API key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

class ApisSettingsScreenViewModel : ViewModel() {
    // BYO Giphy API key (device-local). Blank => the GIF picker's Giphy tab
    // stays hidden; gifbox is unaffected.
    var giphyKey by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            giphyKey = GiphyKeyStorageProvider.getSavedKey().orEmpty()
        }
    }

    fun updateGiphyKey(next: String) {
        // API keys never contain whitespace; strip paste artifacts.
        val cleaned = next.replace(Regex("\\s+"), "")
        giphyKey = cleaned
        viewModelScope.launch { GiphyKeyStorageProvider.setKey(cleaned) }
    }
}