package com.workora.app.presentation.targetcompanies

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workora.app.core.theme.PrimaryBlue
import com.workora.app.domain.model.TargetCompanyVacancy
import com.workora.app.domain.model.TargetCompanyVacancyAnalysis

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TargetCompanyVacanciesScreen(
    companyId: String,
    onNavigateBack: () -> Unit,
    viewModel: TargetCompanyVacanciesViewModel
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val analysesMap by viewModel.analysesMap.collectAsState()
    val analyzingVacancyIds by viewModel.analyzingVacancyIds.collectAsState()
    val selectedAnalysisForModal by viewModel.selectedAnalysisForModal.collectAsState()

    LaunchedEffect(companyId) {
        viewModel.loadVacanciesForCompany(companyId)
    }

    // Modal Sheet / Dialog for AI Analysis View
    selectedAnalysisForModal?.let { (vacancy, analysis) ->
        TargetVacancyAnalysisModal(
            vacancy = vacancy,
            analysis = analysis,
            onDismiss = { viewModel.closeAnalysisModal() },
            onOpenOriginalUrl = {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(vacancy.applyUrl))
                    context.startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(context, "No se pudo abrir la URL: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        val titleText = when (val state = uiState) {
                            is TargetCompanyVacanciesUiState.Loading -> state.companyName
                            is TargetCompanyVacanciesUiState.Success -> state.result.company.name
                            is TargetCompanyVacanciesUiState.Error -> state.companyName
                        }
                        Text(
                            text = titleText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Vacantes en portal corporativo",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrimaryBlue)
            )
        },
        containerColor = Color(0xFFF8F9FA)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = uiState) {
                is TargetCompanyVacanciesUiState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = PrimaryBlue,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Consultando vacantes de ${state.companyName}...",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Realizando petición HTTP al portal corporativo de empleos.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is TargetCompanyVacanciesUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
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
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFD32F2F),
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = "No fue posible consultar el portal de la empresa",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = state.message,
                                    fontSize = 12.sp,
                                    color = Color.DarkGray,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 16.sp
                                )
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = { viewModel.loadVacanciesForCompany(companyId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().height(44.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar consulta", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                is TargetCompanyVacanciesUiState.Success -> {
                    val company = state.result.company
                    val vacancies = state.result.vacancies

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 32.dp)
                    ) {
                        // Header Stats Card
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier.fillMaxWidth().padding(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = company.name,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryBlue
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "🌐 ${company.jobPortalUrl}",
                                                fontSize = 11.sp,
                                                color = Color(0xFF4B5563),
                                                maxLines = 1
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (vacancies.isNotEmpty()) Color(0xFFE8F5E9) else Color(0xFFFFF3E0)
                                        ) {
                                            Text(
                                                text = "${vacancies.size} vacantes",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (vacancies.isNotEmpty()) Color(0xFF2E7D32) else Color(0xFFE65100),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "🕒 Consultado el: ${state.queriedTimestamp}",
                                        fontSize = 11.sp,
                                        color = Color.Gray
                                    )

                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(company.jobPortalUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "No se pudo abrir el portal: ${e.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(40.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Ver todas las vacantes en portal corporativo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (vacancies.isEmpty()) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.SearchOff,
                                            contentDescription = null,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(52.dp)
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        Text(
                                            text = "No encontramos vacantes disponibles en este portal en este momento",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryBlue,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = if (state.result.isJsRenderedOrProtected)
                                                "El portal de empleos utiliza una aplicación dinámica en JavaScript. Puedes abrir el portal directamente en el navegador."
                                            else
                                                "No se encontraron ofertas activas en la lectura HTML. Puedes abrir el portal directamente para revisar.",
                                            fontSize = 12.sp,
                                            color = Color.Gray,
                                            textAlign = TextAlign.Center,
                                            lineHeight = 16.sp
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        Button(
                                            onClick = {
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(company.jobPortalUrl))
                                                    context.startActivity(intent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, "No se pudo abrir la URL: ${e.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Abrir portal web de la empresa", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(
                                items = vacancies,
                                key = { it.id + it.applyUrl }
                            ) { vacancy ->
                                val analysis = analysesMap[vacancy.id]
                                val isAnalyzing = analyzingVacancyIds.contains(vacancy.id)

                                TargetVacancyCard(
                                    vacancy = vacancy,
                                    analysis = analysis,
                                    isAnalyzing = isAnalyzing,
                                    onAnalyzeCv = { viewModel.openAnalysisModal(vacancy) },
                                    onOpenOriginalUrl = {
                                        try {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(vacancy.applyUrl))
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "No se pudo abrir la URL: ${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TargetVacancyCard(
    vacancy: TargetCompanyVacancy,
    analysis: TargetCompanyVacancyAnalysis?,
    isAnalyzing: Boolean,
    onAnalyzeCv: () -> Unit,
    onOpenOriginalUrl: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = vacancy.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(8.dp))

                // Summary Status Badge
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        isAnalyzing -> Color(0xFFE8F0FE)
                        analysis != null -> Color(0xFFE8F5E9)
                        else -> Color(0xFFF3F4F6)
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp, color = PrimaryBlue)
                            Spacer(Modifier.width(4.dp))
                            Text("Generando...", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        } else if (analysis != null) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resumen automático", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        } else {
                            Text("Sin resumen", fontSize = 10.sp, color = Color.Gray)
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFE8F0FE)
                ) {
                    Text(
                        text = "📍 ${vacancy.location}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFF3F4F6)
                ) {
                    Text(
                        text = "💼 ${vacancy.workMode}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.DarkGray,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            // Automatic Summary Section
            if (analysis != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF8F9FA),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "📌 Resumen automático:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = analysis.roleSummary,
                            fontSize = 11.sp,
                            color = Color(0xFF374151),
                            lineHeight = 15.sp,
                            maxLines = if (isExpanded) Int.MAX_VALUE else 3
                        )

                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "🎓 Carrera / Formación: ${analysis.requiredDegree}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1F2937)
                        )

                        if (isExpanded) {
                            if (analysis.responsibilities.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text("📋 Responsabilidades principales:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                                analysis.responsibilities.forEach { item ->
                                    Text("• $item", fontSize = 11.sp, color = Color(0xFF374151), lineHeight = 14.sp)
                                }
                            }

                            if (analysis.requirements.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("📄 Requisitos principales:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                                analysis.requirements.forEach { item ->
                                    Text("• $item", fontSize = 11.sp, color = Color(0xFF374151), lineHeight = 14.sp)
                                }
                            }

                            if (analysis.technologies.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("🛠️ Tecnologías y herramientas:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                                Text(analysis.technologies.joinToString(" • "), fontSize = 11.sp, color = Color.DarkGray)
                            }
                        }

                        TextButton(
                            onClick = { isExpanded = !isExpanded },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Text(
                                text = if (isExpanded) "Ocultar detalles ▴" else "Ver detalles del anuncio ▾",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onAnalyzeCv,
                    enabled = !isAnalyzing,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.weight(1.2f).height(38.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Analizar con IA",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = onOpenOriginalUrl,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryBlue),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Ver vacante",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetVacancyAnalysisModal(
    vacancy: TargetCompanyVacancy,
    analysis: TargetCompanyVacancyAnalysis,
    onDismiss: () -> Unit,
    onOpenOriginalUrl: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Análisis de Compatibilidad IA", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        Text(vacancy.companyName, fontSize = 11.sp, color = Color.Gray)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.Gray)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header Job Title
                Text(
                    text = vacancy.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )

                // Compatibility Score & Level Card
                if (analysis.matchScore > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            analysis.matchScore >= 75 -> Color(0xFFE8F5E9)
                            analysis.matchScore >= 40 -> Color(0xFFFFF3E0)
                            else -> Color(0xFFFFEBEE)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Compatibilidad con tu CV:",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryBlue
                                )
                                Text(
                                    text = "${analysis.matchScore}%",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        analysis.matchScore >= 75 -> Color(0xFF2E7D32)
                                        analysis.matchScore >= 40 -> Color(0xFFE65100)
                                        else -> Color(0xFFC62828)
                                    }
                                )
                            }
                            if (analysis.recommendationText.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "💡 ${analysis.recommendationText}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF1F2937)
                                )
                            }
                        }
                    }
                }

                // 1. Resumen del Puesto
                Column {
                    Text("📌 1. Resumen del puesto", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                    Spacer(Modifier.height(4.dp))
                    Text(analysis.roleSummary, fontSize = 12.sp, color = Color(0xFF374151), lineHeight = 16.sp)
                }

                // 2. Carrera / Formación Solicitada
                Column {
                    Text("🎓 2. Formación académica requerida", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                    Spacer(Modifier.height(4.dp))
                    Text(analysis.requiredDegree, fontSize = 12.sp, color = Color(0xFF374151))
                }

                // 3. Coincidencias con tu CV (Fortalezas)
                if (analysis.matchesWithCv.isNotEmpty()) {
                    Column {
                        Text("🟢 3. Coincidencias con tu CV (Fortalezas)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        Spacer(Modifier.height(4.dp))
                        analysis.matchesWithCv.forEach { match ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFE8F5E9),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            ) {
                                Text("✓ $match", fontSize = 11.sp, color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                }

                // 4. Puntos a Fortalecer (Brechas)
                if (analysis.pointsToStrengthen.isNotEmpty()) {
                    Column {
                        Text("🟠 4. Puntos a fortalecer (Brechas)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                        Spacer(Modifier.height(4.dp))
                        analysis.pointsToStrengthen.forEach { point ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFFFF3E0),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            ) {
                                Text("💡 $point", fontSize = 11.sp, color = Color(0xFFE65100), fontWeight = FontWeight.Medium, modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                }

                // 5. Responsabilidades Principales
                if (analysis.responsibilities.isNotEmpty()) {
                    Column {
                        Text("📋 5. Responsabilidades principales", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        Spacer(Modifier.height(4.dp))
                        analysis.responsibilities.forEach { item ->
                            Text("• $item", fontSize = 12.sp, color = Color(0xFF374151), lineHeight = 16.sp)
                        }
                    }
                }

                // 6. Tecnologías Detectadas
                if (analysis.technologies.isNotEmpty()) {
                    Column {
                        Text("🛠️ 6. Tecnologías y herramientas", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            analysis.technologies.forEach { tech ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFE8F0FE)
                                ) {
                                    Text(
                                        text = tech,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenOriginalUrl,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ver publicación original", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Cerrar", color = Color.DarkGray)
            }
        }
    )
}
