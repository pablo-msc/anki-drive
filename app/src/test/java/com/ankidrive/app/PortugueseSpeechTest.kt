package com.ankidrive.app

import com.ankidrive.app.anki.MedicalTextCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class PortugueseSpeechTest {

    private fun reads(card: String, spoken: String) = assertEquals(spoken, MedicalTextCleaner.cleanForSpeech(card))

    @Test
    fun articles() {
        reads("Art. 5º, XXXV, da CF/88", "artigo quinto, inciso 35, da Constituição Federal de 1988")
        reads("art. 37, § 6º, da CRFB/1988", "artigo 37, parágrafo sexto, da Constituição Federal de 1988")
        reads("arts. 102 e 105 da CF", "artigos 102 e 105 da Constituição Federal")
        reads("art. 103-B, § 4°, III", "artigo 103-B, parágrafo quarto, inciso 3")
        reads("art. 24, I e II, c/c art. 30, II", "artigo 24, incisos 1 e 2, combinado com artigo 30, inciso 2")
        reads("Art. 1o, parágrafo único, inciso IV", "artigo primeiro, parágrafo único, inciso 4")
        reads("§ único e §§ 1º e 2º", "parágrafo único e parágrafos primeiro e segundo")
        reads("art. 5º, caput, LV", "artigo quinto, caput, inciso 55")
    }

    @Test
    fun laws() {
        reads("Lei nº 8.112/90", "Lei número 8.112 de 1990")
        reads("Lei 14.133/2021", "Lei 14.133 de 2021")
        reads("LC 101/2000 e EC nº 45/04", "Lei Complementar 101 de 2000 e Emenda Constitucional número 45 de 2004")
        reads("CPC/15 e CTN", "CPC de 2015 e CTN")
        reads("MP 1.000/20 do MP", "Medida Provisória 1.000 de 2020 do MP")
        reads("SV 13 do STF", "Súmula Vinculante 13 do STF")
        reads("Decreto-Lei 200/67", "Decreto-Lei 200 de 1967")
        reads("RE 1.234.567/SP, Rel. Min. Fulano", "recurso extraordinário 1.234.567/SP, relator ministro Fulano")
    }

    @Test
    fun listsAndCapitals() {
        reads("<div>I - soberania;</div><div>II – cidadania</div>", "1, soberania; 2, cidadania.")
        reads("A) certo<br>C) errado<br>D) nulo", "A) certo. C) errado. D) nulo")
        reads("É INCORRETO afirmar que NÃO cabe ADI no STF", "É incorreto afirmar que não cabe ADI no STF")
        reads("PRESCRIÇÃO e IPTU", "prescrição e IPTU")
        reads("Capítulo II do Título III", "Capítulo 2 do Título 3")
    }

    @Test
    fun plainText() {
        reads("prazo de 10-15 dias", "prazo de 10 a 15 dias")
        reads("Em 31/12/2026, às 10 h, valor de R$ 1.000,50", "Em 31/12/2026, às 10 h, valor de R$ 1.000,50")
        reads("autos 0001234-56.2024.8.09.0051", "autos 0001234-56.2024.8.09.0051")
        reads("Estado &amp; Município &gt; 5%", "Estado e Município maior que 5%")
        reads("a 2ª Turma e a 1a Seção", "a segunda Turma e a primeira Seção")
        reads("p. ex., pena s/ dolo etc.", "por exemplo, pena sem dolo etcétera")
        reads("mane, vs. 5 m²", "mane, versus 5 metros quadrados")
    }
}
