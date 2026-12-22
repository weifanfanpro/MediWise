<template>
  <div class="app-layout" v-if="appStore.isLoggedIn">
    <Sidebar />
    <div class="app-main">
      <Header />
      <main class="app-content">
        <router-view v-slot="{ Component }">
          <transition name="page" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>
  </div>
  <router-view v-else />
  <AppDialogHost />
</template>

<script setup>
import Sidebar from './components/Sidebar.vue'
import Header from './components/Header.vue'
import AppDialogHost from './components/AppDialogHost.vue'
import { useAppStore } from './stores/app'

const appStore = useAppStore()
appStore.restoreSession()
</script>

<style scoped>
.app-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--bg-root);
}

.app-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-width: 0;
}

.app-content {
  flex: 1;
  overflow-y: auto;
  scrollbar-gutter: stable;
  padding: 24px 28px 32px;
  background: var(--bg-root);
  scroll-behavior: smooth;
}
</style>
