<script setup lang="ts">
import { ref, onBeforeMount, onBeforeUnmount } from 'vue';

import logo from '@/assets/media/logo.svg';
import { useRoute, useRouter } from "vue-router";
import { apiClient } from '@/services/api';

import { useAuthRehydrate } from '@/composables/useAuthRehydrate'
import { useUserStore } from '@/stores/userStore';

const router = useRouter();
const route = useRoute();
const username = ref("");
const password = ref("");
const loginError = ref<string>('');
const rememberMe = ref(false);
let errorTimer: ReturnType<typeof setTimeout> | null = null

const { loadAuth } = useAuthRehydrate()

// Where to go after login: the page the route guard sent us from (?redirect=...), if it
// is a path inside this app. Anything else (missing, absolute URL, "//host") goes home,
// so the parameter can't be used to send users to another site.
const redirectTarget = (): string => {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')) {
    return redirect
  }
  return '/home'
}

const userLogin = async () => {
  const response = await apiClient.auth.login({
    username: username.value,
    password: password.value,
    rememberMe: rememberMe.value,
  })

  if (!response.success) {
    loginError.value = response.error.message || 'Login failed'
    if (errorTimer) clearTimeout(errorTimer)
    errorTimer = setTimeout(() => { loginError.value = '' }, 3000)
    return
  }
  await loadAuth({force: true})
  await router.replace(redirectTarget());
}

// Already logged in: skip the login page.
onBeforeMount(async () => {
    await loadAuth({ force: true })
    if (useUserStore().isAuthenticated) {
      await router.replace(redirectTarget());
    }
})

onBeforeUnmount(() => {
  if (errorTimer) clearTimeout(errorTimer)
})
</script>

<template>
  <div class="container">
    <div class="login-block">
      <div class="row d-flex justify-content-center">
        <img alt="Vue logo" class="logo" :src="logo" width="125" height="125" />
        <h1 class="d-flex justify-content-center">Arbitaja</h1>
        
        <div class="form-group form-width text-center">
          <form @submit.prevent="userLogin">
            <input type="text" class="form-control" v-model="username" placeholder="Username" required>
            <input type="password" class="form-control" v-model="password" placeholder="Password" required>
            <div class="checkbox-div">
              <input class="me-2" type="checkbox" id="rememberMe" v-model="rememberMe">
              <label for="rememberMe">Remember me</label>
            </div>
            <button class="btn btn-dark m-1" type="submit">Login</button>
            <RouterLink to="/login/2" class="btn btn-outline-dark m-1">Sign up</RouterLink>
            <Transition>
              <div
                v-if="loginError"
                class="alert alert-danger"
                role="alert"
              >
                <strong>Login failed:</strong> {{ loginError }}
              </div>
            </Transition>
          </form>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.v-enter-active,
.v-leave-active {
  transition: opacity 0.5s ease;
}

.v-enter-from,
.v-leave-to {
  opacity: 0;
}

input {
  margin-bottom: 1rem;
  padding: 1rem;
  border-radius: 1rem;
}

form {
  align-items: center;

}

.form-width {
  max-width: 300px;
}

.login-block {
  padding-top: 20vh;
  padding-bottom: 20vh;
}

.login-menu {
  align-items: center;
  flex-direction: column;
  display: flex;
}

.checkbox-div {
    display: flex;
    align-content: center;
    justify-content: center;
}

input[type="checkbox"] {
    appearance: checkbox;
    -webkit-appearance: none;
    display: flex;
    align-content: center;
    justify-content: center;
    padding: 0.2rem;
    border: 0.25rem solid var(--text-dark);
    border-radius: 0.5rem;
}

input[type="checkbox"]::before {
    content: "";
    width: 0.8rem;
    height: 0.8rem;
    clip-path: polygon(0 0, 50% 0, 100% 0, 100% 100%, 50% 100%, 0 100%);
    transform: scale(0);
    transition-duration: 100ms;
    background-color: var(--text-dark);
}

input[type="checkbox"]:checked::before {
    transform: scale(2);
    clip-path: polygon(28% 38%, 41% 53%, 75% 24%, 86% 38%, 40% 78%, 15% 50%);
    transition-duration: 100ms;
}

</style>
