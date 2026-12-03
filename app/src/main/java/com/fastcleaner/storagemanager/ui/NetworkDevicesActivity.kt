package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.adapter.NetworkDevicesAdapter
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.databinding.ActivityNetworkDevicesBinding
import com.fastcleaner.storagemanager.utils.NetworkScanStore

class NetworkDevicesActivity : BaseViewActivity<ActivityNetworkDevicesBinding>(){
    private lateinit var devicesAdapter: NetworkDevicesAdapter
    override fun initializeActivity() {
        super.initializeActivity()
        setupRecyclerView()
        binding.ivBack.safeClick { finish() }
        val snapshot = NetworkScanStore.getLastSnapshot()
        val devices = snapshot?.devices.orEmpty()
        binding.tvDevices.text=getString(R.string.network_scan_devices)+" (${devices.size})"
        devicesAdapter.submitList(devices)
    }

    private fun setupRecyclerView() {
        devicesAdapter = NetworkDevicesAdapter()
        binding.rvDevices.apply {
            adapter = devicesAdapter
            layoutManager = LinearLayoutManager(this@NetworkDevicesActivity)
            setHasFixedSize(true)
        }
    }

}