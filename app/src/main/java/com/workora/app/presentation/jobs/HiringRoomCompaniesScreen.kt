package com.workora.app.presentation.jobs

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.workora.app.core.theme.PrimaryBlue
import com.workora.app.data.remote.hiringroom.HiringRoomCompanySource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiringRoomCompaniesScreen(
    navController: NavController,
    viewModel: HiringRoomViewModel
) {
    val context = LocalContext.current
    val userProfile by viewModel.userProfile.collectAsState()
    val searchProfile by viewModel.candidateSearchProfile.collectAsState()
    val aiStrategyState by viewModel.aiStrategyState.collectAsState()
    val realDiscoveryState by viewModel.realTimeDiscoveryState.collectAsState()
    val selectedCountry by viewModel.selectedCountry.collectAsState()
    val includeRemote by viewModel.includeRemote.collectAsState()
    val countryCatalog = viewModel.countryCatalog
    val countryFlagMap = viewModel.countryFlagMap
    val subscribedSet = viewModel.subscribedCompanyIds.collectAsState().value
    val searchState = viewModel.companySearchState.collectAsState().value
    val customCompanies = viewModel.customCompanies.collectAsState().value
    val discoveredList by viewModel.discoveredCompanies.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var inputQuery by remember { mutableStateOf("") }
    var activeSearchTerm by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    val allCompanies = (HiringRoomCompanySource.verifiedCompanies + customCompanies).distinctBy { it.id }
    val subscribedCompanies = allCompanies.filter {
        subscribedSet.contains(it.id)
    }

    val cleanQuery = activeSearchTerm.trim().lowercase().replace(" ", "")

    val searchResult = when (searchState) {
        is HiringRoomViewModel.CompanySearchState.Found -> searchState.company to true
        is HiringRoomViewModel.CompanySearchState.Candidate -> searchState.company to false
        else -> null
    }
    val searchResults = searchResult?.let { listOf(it) }.orEmpty()
        .filterNot { (company, _) -> subscribedSet.contains(company.id) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Empresas en HiringRoom", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Regresar",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrimaryBlue)
            )
        },
        containerColor = Color(0xFFF8F9FA)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(scrollState)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.White,
                contentColor = PrimaryBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Descubrir 🔍", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Mis empresas (${subscribedCompanies.size}) 🏢", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                )
            }

            Spacer(Modifier.height(16.dp))

            // Search Row with explicit [ Buscar ] Button next to text input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputQuery,
                    onValueChange = { 
                        inputQuery = it
                        if (it.isBlank()) activeSearchTerm = ""
                    },
                    placeholder = { Text("Nombre de empresa") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = PrimaryBlue) },
                    trailingIcon = {
                        if (inputQuery.isNotBlank()) {
                            IconButton(onClick = { 
                                inputQuery = ""
                                activeSearchTerm = ""
                            }) {
                                Icon(Icons.Default.Clear, contentDescription = "Limpiar", tint = Color.Gray)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PrimaryBlue,
                        unfocusedTextColor = PrimaryBlue,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = Color.LightGray
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                )

                Button(
                    onClick = { activeSearchTerm = inputQuery.trim(); viewModel.searchCompany(inputQuery) },
                    enabled = inputQuery.isNotBlank() && searchState !is HiringRoomViewModel.CompanySearchState.Searching,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryBlue,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(56.dp).widthIn(min = 76.dp, max = 104.dp)
                ) {
                    Text("Buscar", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            Spacer(Modifier.height(16.dp))

            // Search Results Section (Only visible when user pressed Buscar and entered query)
            if (activeSearchTerm.isNotBlank()) {
                Text(
                    text = "🔍 Resultados para '$activeSearchTerm'",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )
                Spacer(Modifier.height(8.dp))

                if (searchState is HiringRoomViewModel.CompanySearchState.Searching) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                        Spacer(Modifier.width(10.dp))
                        Text("Buscando en Internet y validando el portal de Hiring Room…", fontSize = 13.sp, color = Color.DarkGray)
                    }
                } else if (searchResults.isEmpty()) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = when (val state = searchState) {
                                    is HiringRoomViewModel.CompanySearchState.ConnectionError -> state.message
                                    is HiringRoomViewModel.CompanySearchState.SearchError -> state.message
                                    is HiringRoomViewModel.CompanySearchState.NotFound -> state.message
                                    else -> "Presiona Buscar para consultar fuentes web y validar el portal de empleos."
                                },
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE65100),
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Puedes corregir el nombre e intentar nuevamente. Un error de conexión no se interpreta como empresa inexistente.",
                                fontSize = 12.sp,
                                color = Color.DarkGray
                            )
                        }
                    }
                } else {
                    searchResults.forEach { (company, verified) ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = company.logoUrl,
                                        contentDescription = company.name,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(PrimaryBlue)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = company.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = PrimaryBlue
                                        )
                                        Text(
                                            text = if (company.vacanciesCount > 0) "${company.sector} • ${company.vacanciesCount} vacantes" else company.sector,
                                            fontSize = 11.sp,
                                            color = Color.Gray
                                        )
                                        Text(
                                            text = company.hiringRoomUrl,
                                            fontSize = 10.sp,
                                            color = Color(0xFF4B5563),
                                            maxLines = 2
                                        )
                                        Text(
                                            text = if (verified) "Portal verificado" else "Portal probable; revisa la URL antes de confirmar",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF2E7D32)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val publicUrl = viewModel.formatPublicHiringRoomUrl(company.hiringRoomUrl)
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(publicUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .height(38.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Launch,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ver Vacantes", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }

                                    Button(
                                        onClick = {
                                            viewModel.subscribeCompany(company)
                                            activeSearchTerm = ""
                                            inputQuery = ""
                                            viewModel.clearCompanySearch()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = PrimaryBlue,
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (verified) "Suscribir" else "Confirmar y suscribir", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (selectedTab == 0) {
                // TAB 0: DESCUBRIR EMPRESAS POR UBICACIÓN (M3.7)
                Text(
                    text = "Descubre empresas en Hiring Room",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Selecciona un país para descubrir portales corporativos de empleo reales y seguir a las empresas que te interesen.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    lineHeight = 16.sp
                )

                Spacer(Modifier.height(16.dp))

                // Card: Ubicación de búsqueda (Geographic Search Configuration)
                var countryDropdownExpanded by remember { mutableStateOf(false) }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Ubicación de búsqueda",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        ExposedDropdownMenuBox(
                            expanded = countryDropdownExpanded,
                            onExpandedChange = { countryDropdownExpanded = !countryDropdownExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val formattedSelectedCountry = countryFlagMap[selectedCountry] ?: selectedCountry
                            OutlinedTextField(
                                value = formattedSelectedCountry,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("País de búsqueda nacional", fontSize = 12.sp, color = PrimaryBlue, fontWeight = FontWeight.Bold) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryDropdownExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color(0xFF111827),
                                    unfocusedTextColor = Color(0xFF111827),
                                    focusedBorderColor = PrimaryBlue,
                                    unfocusedBorderColor = Color.LightGray,
                                    focusedContainerColor = Color.White,
                                    unfocusedContainerColor = Color.White,
                                    focusedLabelColor = PrimaryBlue,
                                    unfocusedLabelColor = Color.DarkGray
                                )
                            )
                            ExposedDropdownMenu(
                                expanded = countryDropdownExpanded,
                                onDismissRequest = { countryDropdownExpanded = false },
                                modifier = Modifier.background(Color.White)
                            ) {
                                countryCatalog.forEach { country ->
                                    val labelText = countryFlagMap[country] ?: country
                                    DropdownMenuItem(
                                        text = { Text(labelText, fontSize = 13.sp, color = Color(0xFF111827), fontWeight = FontWeight.Medium) },
                                        onClick = {
                                            viewModel.setSelectedCountry(country)
                                            countryDropdownExpanded = false
                                        },
                                        colors = MenuDefaults.itemColors(
                                            textColor = Color(0xFF111827)
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Incluir empleos remotos", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                                Text("Empresas que ofrecen oportunidades remotas e internacionales", fontSize = 11.sp, color = Color.Gray)
                            }
                            Switch(
                                checked = includeRemote,
                                onCheckedChange = { viewModel.setIncludeRemote(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = PrimaryBlue
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // MÓDULO M3.7: PANEL DE CONTROL DE BÚSQUEDA DE EMPRESAS POR UBICACIÓN
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🌐 Búsqueda Web de Empresas",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))

                            val statusBadgeText = when (realDiscoveryState.status) {
                                HiringRoomViewModel.AiDiscoveryStatus.RUNNING -> "🟢 En progreso"
                                HiringRoomViewModel.AiDiscoveryStatus.PAUSED, HiringRoomViewModel.AiDiscoveryStatus.CANCELLED -> "🟠 Pausada"
                                HiringRoomViewModel.AiDiscoveryStatus.COMPLETED -> "✅ Completada"
                                HiringRoomViewModel.AiDiscoveryStatus.ERROR -> "⚠️ Error"
                                else -> "📋 Lista para buscar"
                            }
                            val statusBadgeColor = when (realDiscoveryState.status) {
                                HiringRoomViewModel.AiDiscoveryStatus.RUNNING -> Color(0xFFE8F5E9)
                                HiringRoomViewModel.AiDiscoveryStatus.PAUSED, HiringRoomViewModel.AiDiscoveryStatus.CANCELLED -> Color(0xFFFFF3E0)
                                HiringRoomViewModel.AiDiscoveryStatus.COMPLETED -> Color(0xFFE8F5E9)
                                else -> Color(0xFFF3F4F6)
                            }
                            val statusTextColor = when (realDiscoveryState.status) {
                                HiringRoomViewModel.AiDiscoveryStatus.RUNNING -> Color(0xFF2E7D32)
                                HiringRoomViewModel.AiDiscoveryStatus.PAUSED, HiringRoomViewModel.AiDiscoveryStatus.CANCELLED -> Color(0xFFE65100)
                                HiringRoomViewModel.AiDiscoveryStatus.COMPLETED -> Color(0xFF2E7D32)
                                else -> Color.DarkGray
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = statusBadgeColor,
                                modifier = Modifier.wrapContentWidth()
                            ) {
                                Text(
                                    text = statusBadgeText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusTextColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        val progressFloat = (realDiscoveryState.progressPercentage.toFloat() / 100f).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progressFloat },
                            color = PrimaryBlue,
                            trackColor = Color(0xFFE5E7EB),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (realDiscoveryState.currentQuery.isNotBlank()) realDiscoveryState.currentQuery
                            else "Descubre portales corporativos de empleos reales de Hiring Room en $selectedCountry.",
                            fontSize = 11.sp,
                            color = Color.DarkGray
                        )

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Progreso: ${realDiscoveryState.progressPercentage}% (${realDiscoveryState.completedQueriesCount}/${realDiscoveryState.totalQueriesCount} queries)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue
                            )
                            Text(
                                text = "Encontradas: ${realDiscoveryState.discoveredCompanies.size}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2E7D32)
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (realDiscoveryState.status) {
                                HiringRoomViewModel.AiDiscoveryStatus.RUNNING -> {
                                    Button(
                                        onClick = { viewModel.cancelRealDiscovery() },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100), contentColor = Color.White),
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) {
                                        Text("⏹ Pausar búsqueda", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                HiringRoomViewModel.AiDiscoveryStatus.PAUSED, HiringRoomViewModel.AiDiscoveryStatus.CANCELLED, HiringRoomViewModel.AiDiscoveryStatus.ERROR -> {
                                    Button(
                                        onClick = { viewModel.resumeRealDiscovery() },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) {
                                        Text("▶️ Continuar búsqueda", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                HiringRoomViewModel.AiDiscoveryStatus.COMPLETED -> {
                                    OutlinedButton(
                                        onClick = { viewModel.startRealDiscovery() },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue)
                                    ) {
                                        Text("🔄 Reiniciar búsqueda de empresas", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                else -> {
                                    Button(
                                        onClick = { viewModel.startRealDiscovery() },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) {
                                        Text("🔎 Buscar empresas", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Lista de Empresas Descubiertas en Vivo (M3.3)
                if (realDiscoveryState.discoveredCompanies.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Empresas Descubiertas en Vivo (${realDiscoveryState.discoveredCompanies.size})",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Portales reales verificados encontrados durante la búsqueda. Toca '+ Suscribir' para agregarlos a tus empresas:",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )

                    Spacer(Modifier.height(10.dp))

                    realDiscoveryState.discoveredCompanies.forEach { company ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = company.logoUrl,
                                        contentDescription = company.name,
                                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(PrimaryBlue)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(company.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrimaryBlue)
                                        Text(company.sector, fontSize = 11.sp, color = Color.Gray)
                                        Text(company.hiringRoomUrl, fontSize = 10.sp, color = Color(0xFF4B5563), maxLines = 1)
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                val isSubscribed = subscribedSet.contains(company.id)
                                val publicPortalUrl = viewModel.formatPublicHiringRoomUrl(company.hiringRoomUrl)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(publicPortalUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1.1f).height(38.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ver Vacantes", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }

                                    Button(
                                        onClick = {
                                            if (isSubscribed) {
                                                viewModel.unsubscribeCompany(company.id)
                                            } else {
                                                viewModel.subscribeCompany(company)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isSubscribed) Color(0xFFE8F5E9) else PrimaryBlue,
                                            contentColor = if (isSubscribed) Color(0xFF2E7D32) else Color.White
                                        ),
                                        modifier = Modifier.weight(1f).height(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isSubscribed) Icons.Default.Clear else Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isSubscribed) "✓ Suscrito" else "Suscribir", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                if (realDiscoveryState.discoveredCompanies.isEmpty() && realDiscoveryState.status == HiringRoomViewModel.AiDiscoveryStatus.PENDING) {
                    Spacer(Modifier.height(16.dp))
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TravelExplore,
                                contentDescription = null,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Aún no has buscado empresas",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Presiona 'Iniciar búsqueda real de empresas' para descubrir portales de empleo reales en Ecuador.",
                                fontSize = 12.sp,
                                color = Color.Gray,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            } else {
                // TAB 1: MIS EMPRESAS (SUSCRITAS)
                Text(
                    text = "Empresas Suscritas (${subscribedCompanies.size})",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )
                Text(
                    text = "Si te desunes de una empresa, desaparecerá inmediatamente de tu pantalla:",
                    fontSize = 12.sp,
                    color = Color.Gray
                )

                Spacer(Modifier.height(12.dp))

            if (subscribedCompanies.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Outlined.Business, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "No tienes empresas suscritas",
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Escribe el nombre de una empresa en el buscador de arriba y presiona 'Buscar' para suscribirte.",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            } else {
                subscribedCompanies.forEach { company ->
                    AnimatedVisibility(
                        visible = subscribedSet.contains(company.id),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = company.logoUrl,
                                        contentDescription = company.name,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(PrimaryBlue)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = company.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = PrimaryBlue
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFE8F5E9)
                                            ) {
                                                Text(
                                                    text = "✓ Suscrito",
                                                    color = Color(0xFF2E7D32),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (company.vacanciesCount > 0) "${company.sector} • ${company.vacanciesCount} vacantes" else company.sector,
                                            fontSize = 11.sp,
                                            color = Color.Gray
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(company.hiringRoomUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .height(38.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Launch,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ver Vacantes", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }

                                    Button(
                                        onClick = { viewModel.toggleCompanySubscription(company.id) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFFFEBEE),
                                            contentColor = Color(0xFFD32F2F)
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Desuscribir", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrategyDisplayCard(strategy: HiringRoomViewModel.HiringRoomSearchStrategy) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("✨ Estrategia Inteligente de Búsqueda Generada por IA", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
            Spacer(Modifier.height(4.dp))
            Text(strategy.professionalProfile, fontSize = 12.sp, color = Color.DarkGray, lineHeight = 16.sp)

            if (strategy.primaryAreas.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("🟢 Áreas Principales (Coincidencia Fuerte):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                Spacer(Modifier.height(4.dp))
                strategy.primaryAreas.forEach { item ->
                    Text("• ${item.name}: ${item.reason}", fontSize = 11.sp, color = Color.DarkGray)
                }
            }

            if (strategy.relatedAreas.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("🟡 Áreas Relacionadas (Competencias Compatibles):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                Spacer(Modifier.height(4.dp))
                strategy.relatedAreas.forEach { item ->
                    Text("• ${item.name}: ${item.reason}", fontSize = 11.sp, color = Color.DarkGray)
                }
            }

            if (strategy.exploratoryAreas.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("🔵 Áreas Exploratorias (Oportunidades Adyacentes):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0))
                Spacer(Modifier.height(4.dp))
                strategy.exploratoryAreas.forEach { item ->
                    Text("• ${item.name}: ${item.reason}", fontSize = 11.sp, color = Color.DarkGray)
                }
            }

            if (strategy.searchQueries.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("📋 Consultas preparadas para la búsqueda web (Queries):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    strategy.searchQueries.forEach { query ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFF3F4F6)
                        ) {
                            Text(query, fontSize = 10.sp, color = Color(0xFF374151), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                    }
                }
            }

            if (strategy.recommendedSectors.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("🏢 Sectores Industriales Recomendados:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                Spacer(Modifier.height(4.dp))
                Text(strategy.recommendedSectors.joinToString(" • "), fontSize = 11.sp, color = Color.DarkGray)
            }
        }
    }
}
