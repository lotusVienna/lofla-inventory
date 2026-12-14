package at.noodlefun.checklist

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import at.noodlefun.checklist.ui.App
import at.noodlefun.checklist.ui.AppViewModel
import at.noodlefun.checklist.ui.NoodleFunTheme
import at.noodlefun.checklist.update.UpdateViewModel

class MainActivity : ComponentActivity() {

    private val updateViewModel: UpdateViewModel by viewModels()
    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NoodleFunTheme {
                App(updateViewModel, appViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateViewModel.onResume()
        appViewModel.checkArchive()
        appViewModel.syncIfDue()
    }
}
