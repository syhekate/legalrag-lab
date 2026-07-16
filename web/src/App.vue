<script setup lang="ts">
import { ref } from 'vue'
import { searchLaws } from './api'
import type { SearchResult } from './types'
const examples=['임금 체불','개인정보 무단 공개','스토킹','전세보증금 미반환']
const query=ref(''),submittedQuery=ref(''),results=ref<SearchResult[]>([])
const answerable=ref<boolean|null|undefined>(undefined)
const answer=ref<string|null|undefined>(undefined)
const state=ref<'idle'|'loading'|'success'|'error'>('idle'),errorMessage=ref('')
async function submitSearch(value=query.value){
 const normalized=value.trim(); if(!normalized||state.value==='loading')return
 query.value=normalized;submittedQuery.value=normalized;state.value='loading';results.value=[];answerable.value=undefined;answer.value=undefined;errorMessage.value=''
 try{const response=await searchLaws(normalized);results.value=response.results;answerable.value=response.answerable;answer.value=response.answer;state.value='success'}
 catch(error){errorMessage.value=error instanceof Error?error.message:'알 수 없는 오류가 발생했습니다.';state.value='error'}
}
</script>
<template><div class="page-shell">
<header class="site-header"><div class="brand-mark" aria-hidden="true">L</div><div><h1>LegalRAG Lab</h1><p>일상 언어로 질문하고 관련 대한민국 법령 조문을 찾아보세요.</p></div></header>
<main><section class="hero" aria-labelledby="search-title"><p class="eyebrow">법령 의미 검색</p><h2 id="search-title">어떤 법령이 궁금하신가요?</h2><p class="hero-copy">상황을 편하게 설명하면 관련성이 높은 조문을 찾아드립니다.</p>
<form class="search-form" @submit.prevent="submitSearch()"><label class="sr-only" for="law-query">법률 관련 상황 입력</label><input id="law-query" v-model="query" type="search" placeholder="예: 월급을 못 받았어요" autocomplete="off" :disabled="state==='loading'"><button type="submit" :disabled="!query.trim()||state==='loading'">{{state==='loading'?'검색 중':'검색'}}</button></form>
<div v-if="state==='idle'" class="examples"><span>이런 상황을 검색해 보세요</span><div class="chip-list"><button v-for="example in examples" :key="example" type="button" class="chip" @click="submitSearch(example)">{{example}}</button></div></div></section>
<section class="results-region" aria-live="polite" :aria-busy="state==='loading'">
<div v-if="state==='loading'" class="status-card"><span class="spinner" aria-hidden="true"></span><strong>관련 법령을 찾고 있습니다</strong><p>질문의 의미를 분석해 가장 가까운 조문을 살펴보고 있어요.</p></div>
<div v-else-if="state==='error'" class="status-card error-card" role="alert"><span class="status-icon" aria-hidden="true">!</span><strong>검색을 완료하지 못했습니다</strong><p>{{errorMessage}}</p><button type="button" class="retry-button" @click="submitSearch()">다시 시도</button></div>
<div v-else-if="state==='success'&&results.length===0" class="status-card"><span class="status-icon" aria-hidden="true">?</span><strong>관련 조문을 찾지 못했습니다</strong><p>“{{submittedQuery}}” 대신 상황을 조금 더 구체적으로 설명해 보세요.</p></div>
<template v-else-if="state==='success'"><div class="results-heading"><div><p class="eyebrow">검색 결과</p><h2>“{{submittedQuery}}” 관련 조문</h2></div><div class="results-summary"><span v-if="answerable===true" class="answerable-badge">근거 조문 발견</span><span class="result-count">{{results.length}}건</span></div></div>
<section v-if="answer" class="answer-card" aria-labelledby="answer-heading"><h3 id="answer-heading">근거 기반 요약</h3><p>{{answer}}</p><div class="answer-card-note">아래 조문 원문을 반드시 확인하세요.</div></section>
<div v-if="answerable===false" class="answerability-warning" role="alert">검색된 조문에 질문에 대한 직접 근거가 부족합니다. 아래 조문은 참고용이며, 정확한 판단은 전문가 상담이 필요합니다.</div>
<div class="result-list" :class="{'result-list--deemphasized':answerable===false}"><article v-for="result in results" :key="result.lawName+'-'+result.articleNo" class="result-card"><div class="result-meta"><span class="law-name">{{result.lawName}}</span><span class="score">유사도 {{result.score.toFixed(2)}}</span></div><h3>제{{result.articleNo}}조<span v-if="result.articleTitle">({{result.articleTitle}})</span></h3><p class="snippet">{{result.snippet}}</p><a :href="result.sourceUrl" target="_blank" rel="noopener">원문 보기 <span aria-hidden="true">→</span></a></article></div></template>
</section></main>
<footer>본 서비스는 법령 조문 검색 도구이며 법률 상담을 대체하지 않습니다. 조문 원문은 국가법령정보센터를 확인하세요.</footer>
</div></template>
