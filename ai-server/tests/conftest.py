from app.core.settings import Settings

# 개발자의 .env 값이 테스트 결과를 바꾸지 않게 한다.
Settings.model_config["env_file"] = None
