package at.noodlefun.checklist.ui

import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.update.UpdateViewModel

@Composable
fun App(updateVm: UpdateViewModel, vm: AppViewModel) {
    val update by updateVm.state.collectAsStateWithLifecycle()

    BackHandler(enabled = vm.canGoBack) { vm.back() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
          if (vm.editingId != null && vm.route is Route.Form) {
            Text(
                "Eintrag wird bearbeitet – Änderungen werden vermerkt. · 正在修改已有记录，修改会被标注。",
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).padding(8.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelMedium,
            )
          }
          Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val r = vm.route) {
                Route.Home -> HomeScreen(vm, update, onShowUpdate = updateVm::manualCheck)
                is Route.Form -> when (r.id) {
                    Forms.KUEHL -> KuehlScreen(vm)
                    Forms.WARE -> WareneingangScreen(vm)
                    Forms.REINIGUNG -> ReinigungScreen(vm)
                    Forms.GETRAENKE -> GetraenkeScreen(vm)
                    Forms.SCHAEDLINGE -> KontrollblattScreen(vm)
                    Forms.MASSNAHME -> MassnahmeScreen(vm)
                    Forms.NOTLICHT -> NotlichtScreen(vm)
                    Forms.NOTLICHT_JAHR -> NotlichtJahrScreen(vm)
                    else -> HomeScreen(vm, update, onShowUpdate = updateVm::manualCheck)
                }
                Route.PestHub -> PestHubScreen(vm)
                Route.PestInfo -> PestInfoScreen(vm)
                Route.LightHub -> LightHubScreen(vm)
                is Route.History -> HistoryScreen(vm, r.formId)
                Route.Export -> ExportScreen(vm)
                Route.Archive -> ArchiveScreen(vm)
                Route.Sync -> SyncScreen(vm)
                Route.Settings -> SettingsScreen(vm)
                is Route.ListEdit -> ListEditScreen(vm, r.key)
                Route.Info -> InfoScreen(vm, update, onCheck = updateVm::manualCheck)
            }
          }
        }
    }

    UpdateDialog(
        state = update,
        onUpdate = updateVm::startDownload,
        onInstall = updateVm::installAgain,
        onLater = updateVm::dismiss,
    )
}
